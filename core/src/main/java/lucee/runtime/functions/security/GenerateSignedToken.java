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
package lucee.runtime.functions.security;

import lucee.runtime.PageContext;
import lucee.runtime.exp.PageException;
import lucee.runtime.ext.function.BIF;
import lucee.runtime.security.SignedToken;
import lucee.runtime.op.Caster;

public final class GenerateSignedToken extends BIF {

	private static final long serialVersionUID = 6410738455112903381L;

	public static String call(PageContext pc, String purpose, double timeout, String secret) throws PageException {
		return SignedToken.generate(pc, purpose, timeout, secret);
	}

	@Override
	public Object invoke(PageContext pc, Object[] args) throws PageException {
		String purpose = args.length > 0 && args[0] != null ? Caster.toString(args[0]) : "";
		double timeout = args.length > 1 && args[1] != null ? Caster.toDoubleValue(args[1]) : (double) SignedToken.DEFAULT_TIMEOUT;
		String secret = args.length > 2 && args[2] != null ? Caster.toString(args[2]) : "";
		return call(pc, purpose, timeout, secret);
	}
}
