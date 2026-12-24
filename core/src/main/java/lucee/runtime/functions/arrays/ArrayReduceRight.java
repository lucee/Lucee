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
 * Implements the CFML Function ArrayReduceRight
 */
package lucee.runtime.functions.arrays;

import lucee.runtime.PageContext;
import lucee.runtime.exp.PageException;
import lucee.runtime.ext.function.BIF;
import lucee.runtime.op.Caster;
import lucee.runtime.type.Array;
import lucee.runtime.type.UDF;

public final class ArrayReduceRight extends BIF {

	private static final long serialVersionUID = 4127355920884613971L;

	public static Object call(PageContext pc, Array array, UDF udf) throws PageException {
		return call(pc, array, udf, null);
	}

	public static Object call(PageContext pc, Array array, UDF udf, Object initialValue) throws PageException {
		// same semantics as ArrayReduce (LDEV-4023: visit every index, null elements included), but from the last index down to 1
		for (int i = array.size(); i >= 1; i--) {
			initialValue = udf.call(pc, new Object[] { initialValue, array.get(i, null), Caster.toDouble(i), array }, true);
		}
		return initialValue;
	}

	@Override
	public Object invoke(PageContext pc, Object[] args) throws PageException {
		if (args.length == 2) return call(pc, Caster.toArray(args[0]), Caster.toFunction(args[1]));
		if (args.length == 3) return call(pc, Caster.toArray(args[0]), Caster.toFunction(args[1]), args[2]);

		throw new lucee.runtime.exp.FunctionException(pc, "ArrayReduceRight", 2, 3, args.length);
	}
}
