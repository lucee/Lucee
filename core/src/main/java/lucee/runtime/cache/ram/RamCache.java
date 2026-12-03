/**
 * Copyright (c) 2014, the Railo Company Ltd.
 * Copyright (c) 2015, Lucee Association Switzerland
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either 
 * version 2.1 of the License, or (at your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public 
 * License along with this library.  If not, see <http://www.gnu.org/licenses/>.
 * 
 */
package lucee.runtime.cache.ram;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.commons.collections4.map.ReferenceMap;

import lucee.commons.io.SystemUtil;
import lucee.commons.io.cache.CacheEntry;
import lucee.commons.io.cache.CacheEntryFilter;
import lucee.commons.io.cache.CachePro;
import lucee.commons.io.cache.exp.CacheException;
import lucee.commons.io.log.LogUtil;
import lucee.commons.lang.ParentThreasRefThread;
import lucee.runtime.cache.CacheSupport;
import lucee.runtime.cache.CacheUtil;
import lucee.runtime.cache.ram.ref.HardRef;
import lucee.runtime.cache.ram.ref.Ref;
import lucee.runtime.cache.ram.ref.SoftRef;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigUtil;
import lucee.runtime.engine.CFMLEngineImpl;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Constants;
import lucee.runtime.op.Duplicator;
import lucee.runtime.type.Struct;

public final class RamCache extends CacheSupport {

	public static final int DEFAULT_CONTROL_INTERVAL = 60;

	private static Map<RamCache, String> ramCaches = new ConcurrentHashMap<>();

	private Map<String, Ref<RamCacheEntry>> entries = new ConcurrentHashMap<String, Ref<RamCacheEntry>>();
	private long missCount;
	private int hitCount;

	private long idleTime;
	private long until;
	private int controlInterval = DEFAULT_CONTROL_INTERVAL * 1000;
	private boolean decouple;
	private Thread controller;
	private boolean outOfMemory;

	public static void doNotifyAll(CFMLEngineImpl cfmlEngineImpl) {
		for (RamCache rc: ramCaches.keySet()) {
			SystemUtil.notify(rc);
		}
	}

	// this is used by the config by reflection
	public RamCache() {
		Config config = ThreadLocalPageContext.getConfig();
		if (config != null) {
			CFMLEngineImpl engine = CFMLEngineImpl.toCFMLEngineImpl(ConfigUtil.getEngine(config), null);
			if (engine != null) {
				controller = new Controler(engine, this);
				controller.setName("RamCacheCleaner");
				controller.setDaemon(true);
				controller.start();
			}
		}
	}

	@Override
	public void init(Config config, String cacheName, Struct arguments) throws IOException {
		// RamCache is also used without calling init, because of that we have this test in constructor and
		// here
		if (controller == null) {
			CFMLEngineImpl engine = CFMLEngineImpl.toCFMLEngineImpl(ConfigUtil.getEngine(config), null);
			if (engine != null) {
				controller = new Controler(engine, this);
				controller.setDaemon(true);
				controller.start();
			}
		}
		if (controller == null) throw new IOException("was not able to start controller");

		// out of memory
		this.outOfMemory = Caster.toBooleanValue(arguments.get("outOfMemory", false), false);
		// until
		long until = Caster.toLongValue(arguments.get("timeToLiveSeconds", Constants.LONG_ZERO), Constants.LONG_ZERO) * 1000;
		long idleTime = Caster.toLongValue(arguments.get("timeToIdleSeconds", Constants.LONG_ZERO), Constants.LONG_ZERO) * 1000;

		Object ci = arguments.get("controlIntervall", null);
		if (ci == null) ci = arguments.get("controlInterval", null);
		int intervalInSeconds = Caster.toIntValue(ci, DEFAULT_CONTROL_INTERVAL);
		init(until, idleTime, intervalInSeconds);
	}

	public RamCache init(long until, long idleTime, int intervalInSeconds) {
		this.until = until;
		this.idleTime = idleTime;
		this.controlInterval = intervalInSeconds * 1000;
		return this;
	}

	public void release() {
		entries.clear();
		missCount = 0;
		hitCount = 0;
		idleTime = 0;
		until = 0;
		controlInterval = DEFAULT_CONTROL_INTERVAL * 1000;
		decouple = false;
		if (controller != null && controller.isAlive()) controller.interrupt();
	}

	@Override
	public boolean contains(String key) {
		return _getQuiet(key, null) != null;
	}

	@Override
	public CacheEntry getQuiet(String key, CacheEntry defaultValue) {
		Ref<RamCacheEntry> tmp = entries.get(key);
		RamCacheEntry entry = tmp == null ? null : tmp.get();
		if (entry == null) {
			return defaultValue;
		}
		if (!valid(entry)) {
			entries.remove(key);
			return defaultValue;
		}
		if (decouple) entry = new RamCacheEntry(entry.getKey(), decouple(entry.getValue()), entry.idleTimeSpan(), entry.liveTimeSpan());
		return entry;
	}

	private CacheEntry _getQuiet(String key, CacheEntry defaultValue) {
		Ref<RamCacheEntry> tmp = entries.get(key);
		RamCacheEntry entry = tmp == null ? null : tmp.get();
		if (entry == null) {
			return defaultValue;
		}
		if (!valid(entry)) {
			entries.remove(key);
			return defaultValue;
		}
		return entry;
	}

	@Override
	public CacheEntry getCacheEntry(String key, CacheEntry defaultValue) {
		RamCacheEntry ce = (RamCacheEntry) _getQuiet(key, null);
		if (ce != null) {
			if (decouple) ce = new RamCacheEntry(ce.getKey(), decouple(ce.getValue()), ce.idleTimeSpan(), ce.liveTimeSpan());
			hitCount++;
			return ce.read();
		}
		missCount++;
		return defaultValue;
	}

	@Override
	public long hitCount() {
		return hitCount;
	}

	@Override
	public long missCount() {
		return missCount;
	}

	@Override
	public List<String> keys() {
		List<String> list = new ArrayList<String>();

		Iterator<Entry<String, Ref<RamCacheEntry>>> it = entries.entrySet().iterator();
		Ref<RamCacheEntry> entry;
		while (it.hasNext()) {
			entry = it.next().getValue();
			if (entry != null && valid(entry.get())) list.add(entry.get().getKey());
		}
		return list;
	}

	@Override
	public void put(String key, Object value, Long idleTime, Long until) {
		put(key, value, idleTime, until, false);
	}

	/**
	 * Store an entry that is pinned with a hard reference, preventing it from being garbage collected.
	 * Use this for structural entries (like directory metadata) that must survive memory pressure.
	 */
	public void putPinned(String key, Object value, Long idleTime, Long until) {
		put(key, value, idleTime, until, true);
	}

	private void put(String key, Object value, Long idleTime, Long until, boolean pinned) {
		Ref<RamCacheEntry> tmp = entries.get(key);
		RamCacheEntry entry = tmp == null ? null : tmp.get();
		if (entry == null) {
			RamCacheEntry e = new RamCacheEntry(key, decouple(value), idleTime == null ? this.idleTime : idleTime.longValue(), until == null ? this.until : until.longValue());
			entries.put(key, (pinned || outOfMemory) ? new HardRef<RamCacheEntry>(e) : new SoftRef<RamCacheEntry>(e));
		}
		else entry.update(decouple(value));
	}

	@Override
	public boolean remove(String key) {
		Ref<RamCacheEntry> tmp = entries.remove(key);
		RamCacheEntry entry = tmp == null ? null : tmp.get();
		if (entry == null) {
			return false;
		}
		return valid(entry);

	}

	@Override
	public int remove(CacheEntryFilter filter) throws IOException {
		if (CacheUtil.allowAll(filter)) return clear();

		int count = 0;
		Iterator<Entry<String, Ref<RamCacheEntry>>> it = entries.entrySet().iterator();
		Entry<String, Ref<RamCacheEntry>> e;
		Ref<RamCacheEntry> ref;
		RamCacheEntry entry;
		while (it.hasNext()) {
			e = it.next();
			ref = e.getValue();
			entry = ref == null ? null : ref.get();
			// cleared soft reference or expired entry: drop it, it is not a match
			if (!valid(entry)) {
				entries.remove(e.getKey(), ref);
				continue;
			}
			// raw entry on purpose: filters only read the entry, so no decouple copy is needed
			if (filter.accept(entry)) {
				if (entries.remove(e.getKey(), ref)) count++;
			}
		}
		return count;
	}

	@Override
	public int clear() throws IOException {
		int size = entries.size();
		entries.clear();
		return size;
	}

	public static class Controler extends ParentThreasRefThread {

		private RamCache ramCache;
		private CFMLEngineImpl engine;

		public Controler(CFMLEngineImpl engine, RamCache ramCache) {
			this.engine = engine;
			this.ramCache = ramCache;
		}

		@Override
		public void run() {
			while (engine.isRunning()) {
				try {
					ramCaches.put(ramCache, "");
					SystemUtil.wait(ramCache, ramCache.controlInterval);
					ramCaches.remove(ramCache);
					_run();
				}
				catch (Exception e) {
					addParentStacktrace(e);
					LogUtil.log("application", e);
				}
			}
		}

		private void _run() {
			if (ramCache == null) return;
			Map<String, Ref<RamCacheEntry>> e = ramCache.entries;
			if (e == null) return;
			Collection<Ref<RamCacheEntry>> v = e.values();
			if (v == null) return;

			Iterator<Ref<RamCacheEntry>> it = v.iterator();
			Ref<RamCacheEntry> sr;
			RamCacheEntry rce;
			while (it.hasNext()) {
				sr = it.next();
				if (sr != null && (rce = sr.get()) != null) {
					if (!CacheSupport.valid(rce)) {
						e.remove(rce.getKey());
					}
				}
			}
		}
	}

	@Override
	public void verify() throws CacheException {
		// this cache is in memory and always ok
	}

	@Override
	public CachePro decouple() {
		decouple = true;
		return this;
	}

	private Object decouple(Object value) {
		if (!decouple) return value;
		return Duplicator.duplicate(value, true);
	}

	@Override
	public Struct getCustomInfo() {
		Struct info = super.getCustomInfo();
		info.setEL("outOfMemoryHandling", entries instanceof ReferenceMap);
		return info;
	}

	public boolean isObjectSerialisationSupported() {
		return true;
	}

}
