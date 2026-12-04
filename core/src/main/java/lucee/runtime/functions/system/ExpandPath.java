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
import lucee.commons.io.res.ResourcesImpl.InnerResourceProviderFactory;
import lucee.commons.io.res.util.ResourceUtil;
import lucee.commons.lang.StringUtil;
import lucee.runtime.Mapping;
import lucee.runtime.PageContext;
import lucee.runtime.PageContextImpl;
import lucee.runtime.PageSource;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.config.ConfigWeb;
import lucee.runtime.config.ConfigWebPro;
import lucee.runtime.config.ConfigUtil;
import lucee.runtime.exp.PageException;
import lucee.runtime.ext.function.Function;
import lucee.runtime.net.http.ReqRspUtil;
import lucee.runtime.type.util.ArrayUtil;

public final class ExpandPath implements Function {

	private static final long serialVersionUID = 6192659914120397912L;
	private static final boolean IS_WINDOWS = SystemUtil.isWindows();

	public static String call(PageContext pc, String relPath) throws PageException {
		ConfigWeb config = pc.getConfig();
		relPath = prettifyPath(pc, relPath);

		// a path with a resource scheme is computed from the string, the resource is not resolved
		String scheme = ResourceUtil.getSchemeFromPath(config, relPath);
		if (scheme != null) return ResourceUtil.normalizeSchemePath(scheme, relPath);

		String contextPath = pc.getHttpServletRequest().getContextPath();
		if (!StringUtil.isEmpty(contextPath) && relPath.startsWith(contextPath + "/")) {
			boolean sws = StringUtil.startsWith(relPath, '/');
			relPath = relPath.substring(contextPath.length());
			if (sws && !StringUtil.startsWith(relPath, '/')) relPath = "/" + relPath;
		}

		Resource res;

		if (StringUtil.startsWith(relPath, '/')) {

			PageContextImpl pci = (PageContextImpl) pc;
			ConfigWeb cwi = config;
			Resource[] sources = ((ConfigWebPro) cwi).getResources(pci, mergeMappings(pc.getApplicationContext().getMappings(), pc.getApplicationContext().getComponentMappings()),
					relPath, false, pci.useSpecialMappings(), true, false, true);

			if (!ArrayUtil.isEmpty(sources)) {
				// first check for existing
				for (int i = 0; i < sources.length; i++) {
					if (sources[i] != null && sources[i].exists()) {
						return toReturnValue(relPath, sources[i]);
					}
				}

				// no expand needed
				if (!IS_WINDOWS && !sources[0].exists()) {
					res = pc.getConfig().getResource(relPath);
					if (res.exists()) {
						return toReturnValue(relPath, res);
					}
				}
				for (int i = 0; i < sources.length; i++) {
					res = sources[i];
					if (res != null) {
						return toReturnValue(relPath, res);
					}
				}
			}

			// no expand needed
			else if (!IS_WINDOWS) {
				res = pc.getConfig().getResource(relPath);
				if (res.exists()) {
					return toReturnValue(relPath, res);
				}
			}

			// Resource[] reses =
			// cwi.getPhysicalResources(pc,pc.getApplicationContext().getMappings(),realPath,false,pci.useSpecialMappings(),true);

		}
		relPath = ConfigUtil.replacePlaceholder(relPath, config);
		res = pc.getConfig().getResource(relPath);
		if (res.isAbsolute()) return toReturnValue(relPath, res);

		PageSource ps = pc.getBasePageSource();
		// LDEV-5841: if base page source is null, use current page source instead of falling back to servlet root
		if (ps == null) ps = ((PageContextImpl) pc).getCurrentPageSource();
		res = ps == null ? ResourceUtil.getCanonicalResourceEL(ResourceUtil.toResourceExisting(pc.getConfig(), ReqRspUtil.getRootPath(pc.getServletContext())))
				: ResourceUtil.getResource(pc, ps);

		if (!res.isDirectory()) res = res.getParentResource();
		res = res.getRealResource(relPath);
		return toReturnValue(relPath, res);

	}

	public static Mapping[] mergeMappings(Mapping[] l, Mapping[] r) {
		// callers only read the result, so avoid allocating when one side is empty
		if (r == null || r.length == 0) return l;
		if (l == null || l.length == 0) return r;
		Mapping[] arr = new Mapping[l.length + r.length];
		System.arraycopy(l, 0, arr, 0, l.length);
		System.arraycopy(r, 0, arr, l.length, r.length);
		return arr;
	}

	private static String toReturnValue(String realPath, Resource res) {
		String path;
		char pathChar = '/';
		try {
			path = res.getCanonicalPath();
			pathChar = ResourceUtil.FILE_SEPERATOR;
		}
		catch (Exception e) {
			// for example InvalidPathException for a wildcard like "*.*" on Windows
			path = res.getAbsolutePath();
		}
		boolean pathEndsWithSep = StringUtil.endsWith(path, pathChar);
		boolean realEndsWithSep = StringUtil.endsWith(realPath, '/');

		if (!realEndsWithSep && IS_WINDOWS) realEndsWithSep = StringUtil.endsWith(realPath, '\\');

		if (realEndsWithSep) {
			if (!pathEndsWithSep) path = path + pathChar;
		}
		else if (pathEndsWithSep) {
			path = path.substring(0, path.length() - 1);
		}

		return path;
	}

	private static String prettifyPath(PageContext pc, String path) {
		if (path == null) return null;

		// UNC Path
		if (IS_WINDOWS && path.startsWith("\\\\")) {
			path = path.substring(2);
			path = path.replace('\\', '/');
			return "//" + StringUtil.replace(path, "//", "/", false);
		}

		path = path.replace('\\', '/');

		// virtual file system path
		int index = path.indexOf("://");
		if (index != -1) {
			InnerResourceProviderFactory[] factories = ((ConfigPro) pc.getConfig()).getResourceProviderFactories();
			String scheme = path.substring(0, index).toLowerCase().trim();
			for (int i = 0; i < factories.length; i++) {
				if (scheme.equalsIgnoreCase(factories[i].getScheme())) return scheme + "://" + StringUtil.replace(path.substring(index + 3), "//", "/", false);
			}
		}

		return StringUtil.replace(path, "//", "/", false);
		// TODO /aaa/../bbb/
	}
}