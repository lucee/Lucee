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

package lucee.runtime.functions.xml;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.xml.XMLConstants;
import javax.xml.namespace.NamespaceContext;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpression;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;

import org.w3c.dom.Document;
//import org.apache.xpath.XPathAPI;
//import org.apache.xpath.objects.XObject;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import lucee.commons.lang.StringUtil;
import lucee.runtime.PageContext;
import lucee.runtime.exp.PageException;
import lucee.runtime.ext.function.Function;
import lucee.runtime.op.Caster;
import lucee.runtime.text.xml.XMLCaster;
import lucee.runtime.text.xml.XMLUtil;
import lucee.runtime.text.xml.struct.XMLObject;
import lucee.runtime.text.xml.struct.XMLStruct;
import lucee.runtime.type.Array;
import lucee.runtime.type.ArrayImpl;

/**
 * Implements the CFML Function xmlsearch
 */
public final class XmlSearch implements Function {
	static final long serialVersionUID = 5770611088309897382L;

	private static List<String> operators = new ArrayList<String>();

	private static Map<String, SoftReference<Tmp>> exprs = new ConcurrentHashMap<String, SoftReference<Tmp>>(10, 0.75f);
	// namespace prefixes an expression resolves at compile time (determined by the expression text only)
	private static Map<String, String[]> exprPrefixes = new ConcurrentHashMap<String, String[]>(10, 0.75f);
	private static final String[] NO_PREFIXES = new String[0];

	private static class Tmp {
		private XPathExpression expr;
		private UniversalNamespaceResolver unr;
	}

	private static XPathFactory factory;
	static {
		operators.add("=");
		operators.add("<>");
	}

	public static Object call(PageContext pc, Node node, String expr) throws PageException {
		boolean caseSensitive = true;
		if (node instanceof XMLObject) {
			caseSensitive = ((XMLObject) node).getCaseSensitive();
		}
		if (node instanceof XMLStruct) {
			node = ((XMLStruct) node).toNode();
		}
		return _call(node, expr, caseSensitive);
	}

	public static Object _call(Node node, String strExpr, boolean caseSensitive) throws PageException {
		if (StringUtil.endsWith(strExpr, '/')) strExpr = strExpr.substring(0, strExpr.length() - 1);

		// compile
		Tmp tmp = null;
		{
			try {
				if (factory == null) factory = XPathFactory.newInstance();
				Document doc = XMLUtil.getDocument(node);
				// prefixes are resolved when the expression is compiled, so the cache key has to contain
				// the prefix->uri bindings of the current document, not only the expression text
				String[] prefixes = exprPrefixes.get(strExpr);
				String key = prefixes == null ? null : createKey(strExpr, prefixes, doc);
				SoftReference<Tmp> t = key == null ? null : exprs.get(key);
				tmp = t == null ? null : t.get();
				if (tmp == null) {
					tmp = new Tmp();
					XPath path = factory.newXPath();
					path.setNamespaceContext(tmp.unr = new UniversalNamespaceResolver(doc));
					tmp.expr = path.compile(strExpr);
					prefixes = tmp.unr.getResolvedPrefixes();
					key = createKey(strExpr, prefixes, doc);
					if (exprs.size() > 100) exprs.clear();
					if (exprPrefixes.size() > 100) exprPrefixes.clear();
					exprPrefixes.put(strExpr, prefixes);
					exprs.put(key, new SoftReference<XmlSearch.Tmp>(tmp));
				}
				else {
					tmp.unr.setDocument(doc);
				}
			}
			catch (Exception e) {
				throw Caster.toPageException(e);
			}
		}

		// evaluate
		try {
			Object obj = tmp.expr.evaluate(node, XPathConstants.NODESET);
			return nodelist((NodeList) obj, caseSensitive);
		}
		catch (XPathExpressionException e) {
			String msg = e.getMessage();
			if (msg == null) msg = "";
			try {
				if (msg.indexOf("#BOOLEAN") != -1) return Caster.toBoolean(tmp.expr.evaluate(node, XPathConstants.BOOLEAN));
				else if (msg.indexOf("#NUMBER") != -1) return Caster.toDouble(tmp.expr.evaluate(node, XPathConstants.NUMBER));
				else if (msg.indexOf("#STRING") != -1) return Caster.toString(tmp.expr.evaluate(node, XPathConstants.STRING));
				// TODO XObject.CLASS_NULL ???
			}
			catch (XPathExpressionException ee) {
				throw Caster.toPageException(ee);
			}

			if (msg.equals("java.lang.NullPointerException")) {
				throw new RuntimeException("Failed to parse XML with XPathExpressionException which threw a "
						+ "java.lang.NullPointerException, possibly due to security restrictions set by XMLFeatures", e);
			}
			throw Caster.toPageException(e);
		}
		finally {
			tmp.unr.setDocument(null); // we remove the doc to keep the cache size small
		}
	}

	private static String createKey(String strExpr, String[] prefixes, Document doc) {
		if (prefixes.length == 0) return strExpr;
		StringBuilder sb = new StringBuilder(strExpr);
		String uri;
		for (String prefix: prefixes) {
			uri = UniversalNamespaceResolver.lookup(doc, prefix);
			sb.append('\u0000').append(uri == null ? "\u0001" : uri);
		}
		return sb.toString();
	}

	private static Array nodelist(NodeList list, boolean caseSensitive) throws PageException {
		// NodeList list = rs.nodelist();
		int len = list.getLength();
		Array rtn = new ArrayImpl();
		for (int i = 0; i < len; i++) {
			Node n = list.item(i);
			if (n != null) rtn.append(XMLCaster.toXMLStruct(n, caseSensitive));
		}
		return rtn;
	}

	private static class UniversalNamespaceResolver implements NamespaceContext {
		// the delegate
		private Document sourceDocument;
		private List<String> resolvedPrefixes = new ArrayList<String>();

		/**
		 * This constructor stores the source document to search the namespaces in it.
		 * 
		 * @param document source document
		 */
		public UniversalNamespaceResolver(Document document) {
			sourceDocument = document;
		}

		public void setDocument(Document document) {
			sourceDocument = document;
		}

		/**
		 * The lookup for the namespace uris is delegated to the stored document.
		 * 
		 * @param prefix to search for
		 * @return uri
		 */
		@Override
		public String getNamespaceURI(String prefix) {
			if (resolvedPrefixes != null && !resolvedPrefixes.contains(prefix)) resolvedPrefixes.add(prefix);
			return lookup(sourceDocument, prefix);
		}

		static String lookup(Document doc, String prefix) {
			if (doc == null) return null;
			if (prefix.equals(XMLConstants.DEFAULT_NS_PREFIX)) {
				return doc.lookupNamespaceURI(null);
			}
			return doc.lookupNamespaceURI(prefix);
		}

		/**
		 * returns the prefixes looked up so far (during compilation) and stops recording
		 */
		public String[] getResolvedPrefixes() {
			List<String> list = resolvedPrefixes;
			resolvedPrefixes = null;
			if (list == null || list.isEmpty()) return NO_PREFIXES;
			return list.toArray(new String[list.size()]);
		}

		/**
		 * This method is not needed in this context, but can be implemented in a similar way.
		 */
		@Override
		public String getPrefix(String namespaceURI) {
			return sourceDocument.lookupPrefix(namespaceURI);
		}

		@Override
		public Iterator getPrefixes(String namespaceURI) {
			// not implemented yet
			return null;
		}

	}
}