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
 * Implements the CFML Function replacenocase
 */
package lucee.runtime.functions.string;

import lucee.commons.lang.StringUtil;
import lucee.runtime.PageContext;
import lucee.runtime.exp.FunctionException;
import lucee.runtime.exp.PageException;
import lucee.runtime.ext.function.BIF;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;

public final class ReplaceNoCase extends BIF {

	private static final long serialVersionUID = 4991516019845001690L;

	public static String call(PageContext pc, String str, String sub1, String sub2) throws FunctionException {
		return _call(pc, str, sub1, sub2, true);
	}

	public static String call(PageContext pc, String str, String sub1, String sub2, String scope) throws FunctionException {
		return _call(pc, str, sub1, sub2, !scope.equalsIgnoreCase("all"));
	}

	public static String call(PageContext pc, String input, Object find, String repl, String scope) throws PageException {
		return _call(pc, input, find, repl, !scope.equalsIgnoreCase("all"));
	}

	public static String call(PageContext pc, String input, Object find, String repl) throws PageException {
		return _call(pc, input, find, repl, true);
	}

	private static String _call(PageContext pc, String str, String sub1, String sub2, boolean onlyFirst) throws FunctionException {
		// LDEV-5857: an empty substring finds nothing, same as replace() and ACF
		if (StringUtil.isEmpty(sub1)) return str;
		return StringUtil.replace(str, sub1, sub2, onlyFirst, true);
	}

	private static String _call(PageContext pc, String input, Object find, String repl, boolean onlyFirst) throws PageException {
		if (!Decision.isSimpleValue(find))
			throw new FunctionException(pc, "ReplaceNoCase", 2, "sub1", "When passing three parameters or more, the second parameter must be a String.");
		return _call(pc, input, Caster.toString(find), repl, onlyFirst);
	}

	// LDEV-4454: start (ACF 2021): only occurrences at or after position start (1 based) are replaced
	public static String call(PageContext pc, String str, String sub1, String sub2, String scope, double start) throws PageException {
		return _call(pc, str, sub1, sub2, !scope.equalsIgnoreCase("all"), Caster.toIntValue(start));
	}

	public static String call(PageContext pc, String input, Object find, String repl, String scope, double start) throws PageException {
		if (!Decision.isSimpleValue(find))
			throw new FunctionException(pc, "ReplaceNoCase", 2, "sub1", "When passing three parameters or more, the second parameter must be a String.");
		return _call(pc, input, Caster.toString(find), repl, !scope.equalsIgnoreCase("all"), Caster.toIntValue(start));
	}

	private static String _call(PageContext pc, String str, String sub1, String sub2, boolean onlyFirst, int start) throws PageException {
		if (start < 1)
			throw new FunctionException(pc, "ReplaceNoCase", 5, "start", "The parameter [start] must be greater than or equal to 1, now [" + start + "].");
		if (start == 1 || str.length() == 0) return _call(pc, str, sub1, sub2, onlyFirst);
		if (start > str.length()) return str;
		return str.substring(0, start - 1) + _call(pc, str.substring(start - 1), sub1, sub2, onlyFirst);
	}

	public static String call(PageContext pc, String input, Object struct) throws PageException {
		if (!Decision.isStruct(struct)) throw new FunctionException(pc, "ReplaceNoCase", 2, "sub1", "When passing only two parameters, the second parameter must be a Struct.");
		return StringUtil.replaceStruct(input, Caster.toStruct(struct), true);
	}

	@Override
	public Object invoke(PageContext pc, Object[] args) throws PageException {
		if (args.length == 2) return call(pc, Caster.toString(args[0]), args[1]);
		if (args.length == 3) return call(pc, Caster.toString(args[0]), args[1], Caster.toString(args[2]));
		if (args.length == 4) return call(pc, Caster.toString(args[0]), args[1], Caster.toString(args[2]), Caster.toString(args[3]));
		if (args.length == 5) return call(pc, Caster.toString(args[0]), args[1], Caster.toString(args[2]), Caster.toString(args[3]), Caster.toDoubleValue(args[4]));

		throw new FunctionException(pc, "ReplaceNoCase", 2, 5, args.length);
	}

}
