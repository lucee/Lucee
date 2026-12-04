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
 * Implements the CFML Function getfilefrompath
 */
package lucee.runtime.functions.file;

import lucee.runtime.PageContext;
import lucee.runtime.ext.function.Function;

public final class GetFileFromPath implements Function {
	public static String call(PageContext pc, String path) {
		path = path.replace('\\', '/');
		// get file name
		if (path.endsWith("..")) return ".";
		if (path.endsWith(".") || path.endsWith("/")) return "";
		return invoke(path);
	}

	// string handling only, the path is never resolved
	private static String invoke(String path) {
		int index = path.lastIndexOf('/');
		if (index != -1) return path.substring(index + 1);
		// drive relative windows path like "c:file.txt"
		if (path.length() > 2 && path.charAt(1) == ':' && Character.isLetter(path.charAt(0))) return path.substring(2);
		return path;
	}
}