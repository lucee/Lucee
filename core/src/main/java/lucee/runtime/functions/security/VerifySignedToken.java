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

public final class VerifySignedToken extends BIF {

	private static final long serialVersionUID = -3120884471502936612L;

	public static boolean call(PageContext pc, String token, String purpose, String secret) throws PageException {
		return SignedToken.verify(pc, token, purpose, secret);
	}

	@Override
	public Object invoke(PageContext pc, Object[] args) throws PageException {
		String token = args.length > 0 && args[0] != null ? Caster.toString(args[0]) : null;
		String purpose = args.length > 1 && args[1] != null ? Caster.toString(args[1]) : "";
		String secret = args.length > 2 && args[2] != null ? Caster.toString(args[2]) : "";
		return call(pc, token, purpose, secret);
	}
}
