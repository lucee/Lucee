/**
 *
 * Copyright (c) 2014, the Railo Company Ltd. All rights reserved.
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
 **/
/**
 * Implements the CFML Function expandpath
 */
package lucee.runtime.functions.system;

import lucee.commons.io.SystemUtil;
import lucee.commons.io.res.Resource;
import lucee.commons.io.res.util.ResourceUtil;
import lucee.commons.lang.StringUtil;
import lucee.runtime.Mapping;
import lucee.runtime.PageContext;
import lucee.runtime.PageSource;
import lucee.runtime.ext.function.Function;

public final class ContractPath implements Function {
	public static String call(PageContext pc, String absPath) {
		return call(pc, absPath, false);
	}

	public static String call(PageContext pc, String absPath, boolean placeHolder) {
		// a path with a resource scheme is matched against the mappings by string, the resource is not resolved
		String scheme = ResourceUtil.getSchemeFromPath(pc.getConfig(), absPath);
		if (scheme != null) return contractSchemePath(pc, scheme, absPath);

		Resource res = ResourceUtil.toResourceNotExisting(pc, absPath);
		if (!res.exists()) return absPath;

		if (placeHolder) {
			String cp = SystemUtil.addPlaceHolder(res, null);
			if (!StringUtil.isEmpty(cp)) return cp;
		}

		// Config config=pc.getConfig();
		PageSource ps = pc.toPageSource(res, null);
		if (ps == null) return absPath;

		String realPath = ps.getRealpath();
		realPath = realPath.replace('\\', '/');
		if (StringUtil.endsWith(realPath, '/')) realPath = realPath.substring(0, realPath.length() - 1);

		String mapping = ps.getMapping().getVirtual();
		mapping = mapping.replace('\\', '/');
		if (StringUtil.endsWith(mapping, '/')) mapping = mapping.substring(0, mapping.length() - 1);

		return mapping + realPath;
	}

	private static String contractSchemePath(PageContext pc, String scheme, String absPath) {
		String path = ResourceUtil.normalizeSchemePath(scheme, absPath);
		String result = contractSchemePath(pc.getApplicationContext() == null ? null : pc.getApplicationContext().getMappings(), path);
		if (result == null) result = contractSchemePath(pc.getConfig().getMappings(), path);
		return result == null ? absPath : result;
	}

	private static String contractSchemePath(Mapping[] mappings, String path) {
		if (mappings == null) return null;
		Resource physical;
		String physPath, virtual;
		for (Mapping mapping: mappings) {
			if (!mapping.hasPhysical()) continue;
			physical = mapping.getPhysical();
			if (physical == null) continue;
			physPath = physical.getAbsolutePath().replace('\\', '/');
			if (physPath.indexOf("://") == -1) continue; // local mappings do not match a path with a scheme
			if (StringUtil.endsWith(physPath, '/')) physPath = physPath.substring(0, physPath.length() - 1);
			if (!path.startsWith(physPath) || (path.length() > physPath.length() && path.charAt(physPath.length()) != '/')) continue;

			virtual = mapping.getVirtual().replace('\\', '/');
			if (StringUtil.endsWith(virtual, '/')) virtual = virtual.substring(0, virtual.length() - 1);
			String rest = path.substring(physPath.length());
			return rest.isEmpty() ? (virtual.isEmpty() ? "/" : virtual) : virtual + rest;
		}
		return null;
	}
}
