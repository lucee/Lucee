package lucee.runtime.text.xml;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import lucee.runtime.text.xml.html.HTMLSchema;

/**
 * Repairs malformed XML text so it can be parsed by the normal (namespace aware) XML parser. Used by
 * xmlParse(lenient=true) and cfxml(lenient=true) after the strict parse failed (LDEV-4781).
 * 
 * The repair is a single pass tokenizer that rebuilds well formed XML: it escapes stray ampersands,
 * resolves HTML entities, quotes attribute values, closes unclosed tags, drops stray end tags,
 * removes a BOM or garbage in front of the root element, drops the DOCTYPE and a misplaced XML
 * declaration, wraps the content in a root element if there is none or more than one, and declares
 * namespace prefixes that are used but not declared. Namespaces and prefixes of well formed parts
 * are never changed.
 */
public final class XMLRecovery {

	public static final String ROOT_NAME = "root";
	public static final String UNDECLARED_PREFIX_URI = "urn:x-prefix:";

	private static final String[] VOID_NAMES = new String[] { "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr" };

	private static class SchemaHolder {
		private static final HTMLSchema SCHEMA = new HTMLSchema();
	}

	private final String s;
	private final int len;
	private int pos;
	private Map<String, Integer> endTagPos;
	private String lower; // lazy, only used for the HTML void element look ahead

	private final StringBuilder out;
	private final List<String> stack = new ArrayList<String>();
	private final List<Set<String>> declared = new ArrayList<Set<String>>();
	private final Map<String, Integer> open = new HashMap<String, Integer>();
	private final Map<String, Integer> openLower = new HashMap<String, Integer>();
	private final Set<String> undeclared = new LinkedHashSet<String>();
	private final List<int[]> topText = new ArrayList<int[]>();
	private int topElements = 0;
	private int rootInsert = -1;

	private XMLRecovery(String s) {
		this.s = s;
		this.len = s.length();
		this.out = new StringBuilder(len + 32);
	}

	/**
	 * @return true if the text looks like HTML (a DOCTYPE html or a root element html that does not
	 *         declare a namespace), such input is better handled by the HTML parser
	 */
	public static boolean looksLikeHTML(String s) {
		int len = s.length();
		int i = 0;
		while (i < len) {
			int lt = s.indexOf('<', i);
			if (lt == -1) return false;
			if (s.startsWith("<!--", lt)) {
				int e = s.indexOf("-->", lt + 4);
				if (e == -1) return false;
				i = e + 3;
			}
			else if (s.startsWith("<?", lt)) {
				int e = s.indexOf("?>", lt + 2);
				if (e == -1) return false;
				i = e + 2;
			}
			else if (s.startsWith("<!", lt)) {
				if (s.regionMatches(true, lt, "<!DOCTYPE", 0, 9)) {
					int j = lt + 9;
					while (j < len && Character.isWhitespace(s.charAt(j)))
						j++;
					return s.regionMatches(true, j, "html", 0, 4) && (j + 4 >= len || !isNameChar(s.charAt(j + 4)));
				}
				int e = s.indexOf('>', lt + 2);
				if (e == -1) return false;
				i = e + 1;
			}
			else {
				int j = lt + 1;
				if (!s.regionMatches(true, j, "html", 0, 4)) return false;
				if (j + 4 < len && isNameChar(s.charAt(j + 4))) return false;
				int e = s.indexOf('>', j);
				String tag = e == -1 ? s.substring(j) : s.substring(j, e);
				return tag.indexOf("xmlns") == -1;
			}
		}
		return false;
	}

	/**
	 * @param xml the malformed XML
	 * @return well formed XML text (without XML declaration and DOCTYPE)
	 */
	public static String repair(String xml) {
		int start = 0;
		while (start < xml.length() && xml.charAt(start) == '\uFEFF')
			start++;
		if (start > 0) xml = xml.substring(start);
		XMLRecovery r = new XMLRecovery(xml);
		r.run();
		return r.finish();
	}

	private void run() {
		StringBuilder text = new StringBuilder();
		while (pos < len) {
			char c = s.charAt(pos);
			if (c == '<' && pos + 1 < len) {
				char n = s.charAt(pos + 1);
				if (n == '!') {
					if (s.startsWith("<!--", pos)) {
						int e = s.indexOf("-->", pos + 4);
						if (e != -1) {
							flushText(text);
							comment(s.substring(pos + 4, e));
							pos = e + 3;
							continue;
						}
					}
					else if (s.startsWith("<![CDATA[", pos)) {
						int e = s.indexOf("]]>", pos + 9);
						if (e != -1) {
							flushText(text);
							cdata(s.substring(pos + 9, e));
							pos = e + 3;
							continue;
						}
					}
					else {
						// DOCTYPE or other declaration: dropped
						int e = skipDeclaration(pos);
						if (e != -1) {
							flushText(text);
							pos = e;
							continue;
						}
					}
				}
				else if (n == '?') {
					int e = s.indexOf("?>", pos + 2);
					if (e != -1) {
						flushText(text);
						processingInstruction(s.substring(pos + 2, e));
						pos = e + 2;
						continue;
					}
				}
				else if (n == '/') {
					if (pos + 2 < len && isNameStart(s.charAt(pos + 2))) {
						flushText(text);
						endTag();
						continue;
					}
				}
				else if (isNameStart(n)) {
					flushText(text);
					startTag();
					continue;
				}
			}
			text.append(c);
			pos++;
		}
		flushText(text);
	}

	private String finish() {
		// close what is still open
		while (!stack.isEmpty())
			closeTop();

		boolean wrap;
		if (topElements == 1) {
			// text next to the single root element is garbage (for example in front of the prolog)
			for (int i = topText.size() - 1; i >= 0; i--) {
				int[] r = topText.get(i);
				out.delete(r[0], r[1]);
				if (rootInsert > r[0]) rootInsert -= (r[1] - r[0]);
			}
			wrap = false;
		}
		else wrap = true;

		StringBuilder decl = new StringBuilder();
		for (String p: undeclared)
			decl.append(" xmlns:").append(p).append("=\"").append(UNDECLARED_PREFIX_URI).append(p).append('"');

		if (wrap) {
			return "<" + ROOT_NAME + decl + ">" + out + "</" + ROOT_NAME + ">";
		}
		if (decl.length() > 0 && rootInsert != -1) out.insert(rootInsert, decl);
		return out.toString();
	}

	// ---------- text ----------

	private void flushText(StringBuilder text) {
		if (text.length() == 0) return;
		String t = text.toString();
		text.setLength(0);
		if (stack.isEmpty()) {
			if (t.trim().isEmpty()) return;
			int start = out.length();
			appendText(out, t, false);
			if (out.length() > start) topText.add(new int[] { start, out.length() });
			return;
		}
		appendText(out, t, false);
	}

	private void appendText(StringBuilder sb, String t, boolean attr) {
		int l = t.length();
		for (int i = 0; i < l; i++) {
			char c = t.charAt(i);
			if (c == '&') {
				i = entity(sb, t, i);
				continue;
			}
			if (c == '<') {
				sb.append("&lt;");
				continue;
			}
			if (c == '>') {
				sb.append("&gt;");
				continue;
			}
			if (attr) {
				if (c == '"') {
					sb.append("&quot;");
					continue;
				}
				if (c == '\t') {
					sb.append("&#9;");
					continue;
				}
				if (c == '\n') {
					sb.append("&#10;");
					continue;
				}
				if (c == '\r') {
					sb.append("&#13;");
					continue;
				}
			}
			if (Character.isHighSurrogate(c)) {
				if (i + 1 < l && Character.isLowSurrogate(t.charAt(i + 1))) {
					sb.append(c).append(t.charAt(++i));
				}
				continue; // lone surrogate: dropped
			}
			if (isXmlChar(c)) sb.append(c);
		}
	}

	/**
	 * handles the ampersand at position i of t, returns the position of the last consumed character
	 */
	private int entity(StringBuilder sb, String t, int i) {
		int l = t.length();
		int semi = -1;
		if (i + 1 < l) {
			int max = Math.min(l, i + 34);
			for (int j = i + 1; j < max; j++) {
				char c = t.charAt(j);
				if (c == ';') {
					semi = j;
					break;
				}
				if (!(Character.isLetterOrDigit(c) || c == '#' || c == '_' || c == '-' || c == '.' || c == ':')) break;
			}
		}
		if (semi == -1) {
			sb.append("&amp;");
			return i;
		}
		String name = t.substring(i + 1, semi);
		if (name.isEmpty()) {
			sb.append("&amp;");
			return i;
		}
		if (name.charAt(0) == '#') {
			int cp = -1;
			try {
				if (name.length() > 2 && (name.charAt(1) == 'x' || name.charAt(1) == 'X')) cp = Integer.parseInt(name.substring(2), 16);
				else if (name.length() > 1) cp = Integer.parseInt(name.substring(1), 10);
			}
			catch (NumberFormatException nfe) {
				cp = -1;
			}
			if (cp == -1) {
				sb.append("&amp;");
				return i;
			}
			if (isXmlCodePoint(cp)) sb.append("&#").append(cp).append(';');
			return semi; // an invalid character reference is dropped
		}
		if ("amp".equals(name) || "lt".equals(name) || "gt".equals(name) || "quot".equals(name) || "apos".equals(name)) {
			sb.append('&').append(name).append(';');
			return semi;
		}
		if (isNameStart(name.charAt(0))) {
			int cp = SchemaHolder.SCHEMA.getEntity(name);
			if (cp > 0 && isXmlCodePoint(cp)) {
				sb.append("&#").append(cp).append(';');
				return semi;
			}
		}
		sb.append("&amp;");
		return i;
	}

	// ---------- other nodes ----------

	/** appends the characters that are valid in XML, a surrogate is only valid as part of a pair */
	private static void appendValid(StringBuilder sb, String t) {
		int l = t.length();
		for (int i = 0; i < l; i++) {
			char c = t.charAt(i);
			if (Character.isHighSurrogate(c)) {
				if (i + 1 < l && Character.isLowSurrogate(t.charAt(i + 1))) sb.append(c).append(t.charAt(++i));
			}
			else if (isXmlChar(c)) sb.append(c);
		}
	}

	private void comment(String c) {
		StringBuilder v = new StringBuilder();
		appendValid(v, c);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < v.length(); i++) {
			char ch = v.charAt(i);
			if (ch == '-' && sb.length() > 0 && sb.charAt(sb.length() - 1) == '-') sb.append(' ');
			sb.append(ch);
		}
		if (sb.length() > 0 && sb.charAt(sb.length() - 1) == '-') sb.append(' ');
		out.append("<!--").append(sb).append("-->");
	}

	private void cdata(String c) {
		if (stack.isEmpty()) {
			// text outside of the root, handled like text
			if (!c.trim().isEmpty()) {
				int start = out.length();
				appendText(out, c.replace("&", "&amp;"), false);
				if (out.length() > start) topText.add(new int[] { start, out.length() });
			}
			return;
		}
		StringBuilder sb = new StringBuilder();
		appendValid(sb, c);
		out.append("<![CDATA[").append(sb).append("]]>");
	}

	private void processingInstruction(String pi) {
		int i = 0;
		while (i < pi.length() && isNameChar(pi.charAt(i)))
			i++;
		String target = pi.substring(0, i);
		if (target.isEmpty() || !isNameStart(target.charAt(0)) || target.charAt(0) == ':' || target.indexOf(':') != -1 || target.equalsIgnoreCase("xml")) return;
		if (i < pi.length() && !Character.isWhitespace(pi.charAt(i))) return;
		StringBuilder sb = new StringBuilder();
		appendValid(sb, pi);
		out.append("<?").append(sb).append("?>");
	}

	/** end position (exclusive) of a declaration like a DOCTYPE, or -1 */
	private int skipDeclaration(int from) {
		int i = from + 2;
		int bracket = 0;
		char quote = 0;
		while (i < len) {
			char c = s.charAt(i);
			if (quote != 0) {
				if (c == quote) quote = 0;
			}
			else if (c == '"' || c == '\'') quote = c;
			else if (c == '[') bracket++;
			else if (c == ']') bracket--;
			else if (c == '>' && bracket <= 0) return i + 1;
			i++;
		}
		return -1;
	}

	// ---------- tags ----------

	private void startTag() {
		int i = pos + 1;
		int ns = i;
		while (i < len && isNameChar(s.charAt(i)))
			i++;
		String name = fixElementName(s.substring(ns, i));

		List<String> attrNames = new ArrayList<String>();
		List<String> attrValues = new ArrayList<String>();
		Set<String> seen = new HashSet<String>();
		boolean selfClose = false;

		while (i < len) {
			char c = s.charAt(i);
			if (Character.isWhitespace(c)) {
				i++;
				continue;
			}
			if (c == '>') {
				i++;
				break;
			}
			if (c == '/') {
				i++;
				if (i < len && s.charAt(i) == '>') {
					selfClose = true;
					i++;
					break;
				}
				continue;
			}
			if (c == '<') break; // a new tag starts, the current one is unterminated
			if (!isNameStart(c)) {
				i++; // garbage
				continue;
			}
			int as = i;
			while (i < len && isNameChar(s.charAt(i)))
				i++;
			String an = fixName(s.substring(as, i));
			int j = i;
			while (j < len && Character.isWhitespace(s.charAt(j)))
				j++;
			String value;
			if (j < len && s.charAt(j) == '=') {
				j++;
				while (j < len && Character.isWhitespace(s.charAt(j)))
					j++;
				if (j < len && (s.charAt(j) == '"' || s.charAt(j) == '\'')) {
					char q = s.charAt(j);
					int e = s.indexOf(q, j + 1);
					if (e == -1) {
						// unterminated quote: up to the end of the tag
						e = s.indexOf('>', j + 1);
						if (e == -1) e = len;
						value = s.substring(j + 1, e);
						j = e;
					}
					else {
						value = s.substring(j + 1, e);
						j = e + 1;
					}
				}
				else {
					int e = j;
					while (e < len && !Character.isWhitespace(s.charAt(e)) && s.charAt(e) != '>' && !(s.charAt(e) == '/' && e + 1 < len && s.charAt(e + 1) == '>')
							&& s.charAt(e) != '<')
						e++;
					value = s.substring(j, e);
					j = e;
				}
				i = j;
			}
			else {
				value = an; // attribute without value, like in HTML
			}
			if (!seen.add(an)) continue;
			attrNames.add(an);
			attrValues.add(value);
		}
		pos = i;

		// is it a HTML void element with no end tag (<br>)
		if (!selfClose && isVoid(name) && !hasEndTag(name, pos)) selfClose = true;

		// render the values (escaped) now, to know if they are empty
		for (int k = 0; k < attrValues.size(); k++) {
			StringBuilder v = new StringBuilder();
			appendText(v, attrValues.get(k), true);
			attrValues.set(k, v.toString());
		}

		// namespace declarations of this element
		Set<String> decl = new HashSet<String>();
		for (int k = 0; k < attrNames.size(); k++) {
			String an = attrNames.get(k);
			if (an.equals("xmlns")) {
				decl.add("");
			}
			else if (an.startsWith("xmlns:")) {
				String dp = an.substring(6);
				if (attrValues.get(k).isEmpty() || dp.equals("xml") || dp.equals("xmlns")) { // not allowed
					attrNames.remove(k);
					attrValues.remove(k);
					k--;
					continue;
				}
				decl.add(an.substring(6));
			}
		}
		push(name, decl);

		checkPrefix(name);
		boolean topLevel = stack.size() == 1;
		if (topLevel) topElements++;

		out.append('<').append(name);
		if (topLevel && topElements == 1) rootInsert = out.length();
		for (int k = 0; k < attrNames.size(); k++) {
			String an = attrNames.get(k);
			if (!an.equals("xmlns") && !an.startsWith("xmlns:")) checkAttrPrefix(an);
			out.append(' ').append(an).append("=\"").append(attrValues.get(k)).append('"');
		}
		if (selfClose) {
			out.append("/>");
			pop();
		}
		else out.append('>');
	}

	private void endTag() {
		int i = pos + 2;
		int ns = i;
		while (i < len && isNameChar(s.charAt(i)))
			i++;
		String name = fixElementName(s.substring(ns, i));
		int e = s.indexOf('>', i);
		pos = e == -1 ? len : e + 1;

		int idx = -1;
		if (open.containsKey(name)) {
			for (int k = stack.size() - 1; k >= 0; k--) {
				if (stack.get(k).equals(name)) {
					idx = k;
					break;
				}
			}
		}
		else if (openLower.containsKey(name.toLowerCase())) {
			// HTML like carelessness with the case
			for (int k = stack.size() - 1; k >= 0; k--) {
				if (stack.get(k).equalsIgnoreCase(name)) {
					idx = k;
					break;
				}
			}
		}
		if (idx == -1) return; // stray end tag
		while (stack.size() > idx)
			closeTop();
	}

	private void closeTop() {
		String name = pop();
		out.append("</").append(name).append('>');
	}

	private void push(String name, Set<String> decl) {
		stack.add(name);
		declared.add(decl);
		Integer c = open.get(name);
		open.put(name, c == null ? 1 : c + 1);
		String l = name.toLowerCase();
		c = openLower.get(l);
		openLower.put(l, c == null ? 1 : c + 1);
	}

	private String pop() {
		String name = stack.remove(stack.size() - 1);
		declared.remove(declared.size() - 1);
		if (open.get(name) == 1) open.remove(name);
		else open.put(name, open.get(name) - 1);
		String l = name.toLowerCase();
		if (openLower.get(l) == 1) openLower.remove(l);
		else openLower.put(l, openLower.get(l) - 1);
		return name;
	}

	// ---------- names and namespaces ----------

	private void checkPrefix(String qname) {
		int idx = qname.indexOf(':');
		if (idx == -1) return;
		String prefix = qname.substring(0, idx);
		if (!isDeclared(prefix)) undeclared.add(prefix);
	}

	private void checkAttrPrefix(String qname) {
		checkPrefix(qname);
	}

	private boolean isDeclared(String prefix) {
		if (prefix.equals("xml") || prefix.equals("xmlns")) return true;
		for (int i = declared.size() - 1; i >= 0; i--) {
			if (declared.get(i).contains(prefix)) return true;
		}
		return false;
	}

	/**
	 * makes sure the name is a valid qualified name: at most one colon, and each part is a valid NCName
	 * (does not start with a digit, "-" or "."); the prefix "xmlns" is reserved
	 */
	private static String fixName(String name) {
		int st = 0;
		int en = name.length();
		while (st < en && name.charAt(st) == ':')
			st++;
		while (en > st && name.charAt(en - 1) == ':')
			en--;
		name = name.substring(st, en);
		int idx = name.indexOf(':');
		if (idx == -1) return fixPart(name);
		String prefix = fixPart(name.substring(0, idx));
		String local = fixPart(name.substring(idx + 1).replace(':', '_'));
		return prefix + ":" + local;
	}

	private static String fixElementName(String name) {
		name = fixName(name);
		if (name.startsWith("xmlns:")) name = "xmlns_" + name.substring(6);
		return name;
	}

	private static String fixPart(String part) {
		if (part.isEmpty()) return "_";
		if (!isNameStart(part.charAt(0))) return "_" + part;
		return part;
	}

	private boolean isVoid(String name) {
		for (String v: VOID_NAMES) {
			if (v.equalsIgnoreCase(name)) return true;
		}
		return false;
	}

	private boolean hasEndTag(String name, int from) {
		if (lower == null) {
			lower = s.toLowerCase();
			endTagPos = new HashMap<String, Integer>();
		}
		if (lower.length() != len) return false; // lower casing changed the length, be safe
		String key = name.toLowerCase();
		Integer cached = endTagPos.get(key);
		if (cached != null && (cached == -1 || cached >= from)) return cached != -1; // the position of the next end tag is known
		int p = lower.indexOf("</" + key, from);
		endTagPos.put(key, p);
		return p != -1;
	}

	private static boolean isNameStart(char c) {
		return c == '_' || c == ':' || (c < 128 ? (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') : Character.isLetter(c));
	}

	private static boolean isNameChar(char c) {
		if (c < 128) return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == ':' || c == '-' || c == '.';
		return Character.isLetterOrDigit(c) || c == 0xB7;
	}

	private static boolean isXmlChar(char c) {
		return c == 0x9 || c == 0xA || c == 0xD || (c >= 0x20 && c <= 0xD7FF) || (c >= 0xE000 && c <= 0xFFFD);
	}

	private static boolean isXmlCodePoint(int cp) {
		return cp == 0x9 || cp == 0xA || cp == 0xD || (cp >= 0x20 && cp <= 0xD7FF) || (cp >= 0xE000 && cp <= 0xFFFD) || (cp >= 0x10000 && cp <= 0x10FFFF);
	}
}
