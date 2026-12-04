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
 * Implements the CFML Function xmlparse
 */
package lucee.runtime.functions.xml;

import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import lucee.commons.lang.StringUtil;
import lucee.runtime.PageContext;
import lucee.runtime.exp.FunctionException;
import lucee.runtime.exp.PageException;
import lucee.runtime.ext.function.BIF;
import lucee.runtime.ext.function.Function;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.text.xml.XMLCaster;
import lucee.runtime.text.xml.XMLUtil;

public final class XmlParse extends BIF implements Function {

	private static final long serialVersionUID = -855751130125993125L;

	public static Node call(PageContext pc, String string) throws PageException {
		return call(pc, string, false, null, false);
	}

	public static Node call(PageContext pc, String string, boolean caseSensitive) throws PageException {
		return call(pc, string, caseSensitive, null, false);
	}

	public static Node call(PageContext pc, String string, boolean caseSensitive, Object strValidator) throws PageException {
		return call(pc, string, caseSensitive, strValidator, false);
	}

	public static Node call(PageContext pc, String strXML, boolean caseSensitive, Object strValidator, boolean lenient) throws PageException {
		try {
			if (lenient) {
				// LDEV-4781: strict namespace aware parse first, repair only if that fails
				return XMLCaster.toXMLStruct(XMLUtil.parseLenient(pc, XMLUtil.toLenientText(pc, StringUtil.trim(strXML, true, true, ""), true), Decision.isStruct(strValidator) ? Caster.toStruct(strValidator) : null),
						caseSensitive);
			}
			InputSource xml = XMLUtil.toInputSource(pc, StringUtil.trim(strXML, true, true, ""), true);
			if (Decision.isStruct(strValidator)) {
				return XMLCaster.toXMLStruct(XMLUtil.parse(pc, xml, Caster.toStruct(strValidator), null, lenient), caseSensitive);
			}
			InputSource validator = StringUtil.isEmpty(Caster.toString(strValidator)) ? null : XMLUtil.toInputSource(pc, Caster.toString(strValidator).trim(), true);
			return XMLCaster.toXMLStruct(XMLUtil.parse(pc, xml, validator, lenient), caseSensitive);
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	@Override
	public Object invoke(PageContext pc, Object[] args) throws PageException {
		if (args.length == 4) return call(pc, Caster.toString(args[0]), Caster.toBooleanValue(args[1]), args[2], Caster.toBooleanValue(args[3]));
		if (args.length == 3) return call(pc, Caster.toString(args[0]), Caster.toBooleanValue(args[1]), args[2]);
		if (args.length == 2) return call(pc, Caster.toString(args[0]), Caster.toBooleanValue(args[1]));
		if (args.length == 1) return call(pc, Caster.toString(args[0]));
		throw new FunctionException(pc, "XmlParse", 1, 4, args.length);
	}
}