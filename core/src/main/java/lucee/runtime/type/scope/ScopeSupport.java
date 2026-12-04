/**
 * Copyright (c) 2014, the Railo Company Ltd.
 * Copyright (c) 2015, Lucee Association Switzerland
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
 */
package lucee.runtime.type.scope;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;

import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.io.SystemUtil;
import lucee.commons.lang.StringUtil;
import lucee.commons.net.URLDecoder;
import lucee.commons.net.URLItem;
import lucee.runtime.PageContext;
import lucee.runtime.dump.DumpData;
import lucee.runtime.dump.DumpProperties;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.ExpressionException;
import lucee.runtime.exp.PageRuntimeException;
import lucee.runtime.listener.ApplicationContext;
import lucee.runtime.op.Caster;
import lucee.runtime.security.ScriptProtect;
import lucee.runtime.type.Array;
import lucee.runtime.type.ArrayImpl;
import lucee.runtime.type.CastableStruct;
import lucee.runtime.type.Collection;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.util.ListUtil;
import lucee.runtime.type.util.StructUtil;

/**
 * Simple implementation of a Scope, for general use.
 */
public abstract class ScopeSupport extends StructImpl implements Scope {

	private static final long serialVersionUID = -4185219623238374574L;

	private String name;
	private String dspName;
	private static int _id = 0;
	private int id = 0;
	private static final byte[] EMPTY = "".getBytes();
	private static final boolean BRACKET_NOTATION_ENABLED = Caster.toBooleanValue(SystemUtil.getSystemPropOrEnvVar("lucee.formUrlAsStruct.bracket.notation", null), true);
	/** Default cap on form or URL parameters in one request (each repeated name counts). 0 means no limit. */
	public static final int DEFAULT_MAX_PARAMETERS = 10000;

	/**
	 * Field <code>isInit</code>
	 */
	protected boolean isInit;
	private int type;

	/**
	 * constructor for ScopeSupport
	 * 
	 * @param name name of the scope
	 * @param type scope type (SCOPE_APPLICATION,SCOPE_COOKIE use)
	 * @param mapType mean that the struct has predictable iteration order this make the input order fix
	 */
	public ScopeSupport(String name, int type, int mapType) {
		super(mapType);
		this.name = name;
		this.type = type;
		id = ++_id;
	}

	public ScopeSupport(String name, int type, int mapType, int initalCapacity) {
		super(mapType, initalCapacity);
		this.name = name;
		this.type = type;
		id = ++_id;
	}

	@Override

	public DumpData toDumpData(PageContext pageContext, int maxlevel, DumpProperties dp) {
		return toDumpData(pageContext, maxlevel, dp, this, dspName);
	}

	public static DumpData toDumpData(PageContext pageContext, int maxlevel, DumpProperties dp, Struct sct, String dspName) {
		if (StringUtil.isEmpty(dspName)) dspName = "Scope";

		return StructUtil.toDumpTable(sct, dspName, pageContext, maxlevel, dp);

	}

	protected ExpressionException invalidKey(String key) {
		return new ExpressionException("variable [" + key + "] doesn't exist in " + StringUtil.ucFirst(name) + " Scope (keys:" + ListUtil.arrayToList(keys(), ",") + ")");
	}

	/**
	 * write parameter defined in a query string (name1=value1&amp;name2=value2) to the scope
	 * 
	 * @param str Query String
	 * @return parsed name value pair
	 */
	protected static URLItem[] setFromQueryString(String str) {
		return setFrom___(str, '&');
	}

	protected static URLItem[] setFromTextPlain(String str) {
		return setFrom___(str, '\n');
	}

	protected static URLItem[] setFrom___(String tp, char delimiter) {
		if (tp == null) return new URLItem[0];
		Array arr = ListUtil.listToArrayRemoveEmpty(tp, delimiter);
		URLItem[] pairs = new URLItem[arr.size()];

		// Array item;
		int index;
		String name;

		for (int i = 1; i <= pairs.length; i++) {
			name = Caster.toString(arr.get(i, ""), "");
			// if(name.length()==0) continue;

			index = name.indexOf('=');
			if (index != -1) pairs[i - 1] = new URLItem(name.substring(0, index), name.substring(index + 1), true);
			else pairs[i - 1] = new URLItem(name, "", true);

		}
		return pairs;
	}

	protected static byte[] getBytes(String str) {
		return str.getBytes();
	}

	protected static byte[] getBytes(String str, String encoding) {
		try {
			return str.getBytes(encoding);
		}
		catch (UnsupportedEncodingException e) {
			return EMPTY;
		}
	}

	/**
	 * Resolve the form/URL parameter cap. A value greater than 0 is the limit; 0 or less means no limit.
	 * Application.cfc ({@code this.formMaxParameters}) and the server / {@code .CFConfig.json} setting
	 * {@code formMaxParameters} win over the system property / environment variable
	 * {@code lucee.form.maxParameters} / {@code LUCEE_FORM_MAXPARAMETERS}. The default is
	 * {@link #DEFAULT_MAX_PARAMETERS}.
	 */
	protected static int resolveMaxParameters(ApplicationContext ac) {
		if (ac == null) {
			PageContext pc = ThreadLocalPageContext.get();
			if (pc != null) ac = pc.getApplicationContext();
		}
		if (ac != null) return ac.getFormMaxParameters();
		return Caster.toIntValue(SystemUtil.getSystemPropOrEnvVar("lucee.form.maxParameters", null), DEFAULT_MAX_PARAMETERS);
	}

	/**
	 * Fail the request when {@code raw} has more entries than the configured limit. Each repeated name
	 * counts as one parameter. Does nothing when the limit is 0 or less.
	 */
	protected static void checkParameterCount(URLItem[] raw, ApplicationContext ac) {
		int max = resolveMaxParameters(ac);
		if (max > 0 && raw != null && raw.length > max) {
			throw new PageRuntimeException(new ApplicationException("The request exceeds the maximum number of form or URL parameters (" + max
					+ "). Increase lucee.form.maxParameters, LUCEE_FORM_MAXPARAMETERS, this.formMaxParameters, or the formMaxParameters setting in .CFConfig.json if this request is intended. Set the value to 0 for no limit."));
		}
	}

	protected void fillDecodedEL(URLItem[] raw, String encoding, boolean scriptProteced, boolean sameAsArray, boolean formUrlAsStruct) {
		fillDecodedEL(raw, encoding, scriptProteced, sameAsArray, formUrlAsStruct, null);
	}

	protected void fillDecodedEL(URLItem[] raw, String encoding, boolean scriptProteced, boolean sameAsArray, boolean formUrlAsStruct, ApplicationContext ac) {
		try {
			fillDecoded(raw, encoding, scriptProteced, sameAsArray, formUrlAsStruct, ac);
		}
		catch (PageRuntimeException pre) {
			throw pre;
		}
		catch (UnsupportedEncodingException e) {
			try {
				fillDecoded(raw, "iso-8859-1", scriptProteced, sameAsArray, formUrlAsStruct, ac);
			}
			catch (PageRuntimeException pre) {
				throw pre;
			}
			catch (Exception e1) {
			}
		}
		catch (Exception e) {
		}
	}

	/**
	 * fill th data from given strut and decode it
	 * 
	 * @param raw
	 * @param encoding
	 * @throws UnsupportedEncodingException
	 * @throws ApplicationException
	 */
	protected void fillDecoded(URLItem[] raw, String encoding, boolean scriptProteced, boolean sameAsArray, boolean formUrlAsStruct) throws UnsupportedEncodingException {
		fillDecoded(raw, encoding, scriptProteced, sameAsArray, formUrlAsStruct, null);
	}

	protected void fillDecoded(URLItem[] raw, String encoding, boolean scriptProteced, boolean sameAsArray, boolean formUrlAsStruct, ApplicationContext ac)
			throws UnsupportedEncodingException {
		clear();
		checkParameterCount(raw, ac);
		try {
			String name, value;
			// Object curr;
			for (int i = 0; i < raw.length; i++) {
				name = raw[i].getName();
				value = raw[i].getValue();
				if (raw[i].isUrlEncoded()) {
					try {
						name = URLDecoder.decode(name, encoding, true);
						value = URLDecoder.decode(value, encoding, true);
					}
					catch (ApplicationException ae) {
						// invalid encoding comes from the client (e.g. bots), the value is kept as is and the request goes on
						LogUtil.log(Log.LEVEL_DEBUG, "encoding", ae);
					}
				}

				if (formUrlAsStruct && (name.indexOf('.') != -1 || name.indexOf('[') != -1)) {
					// If bracket notation is disabled and the name contains brackets, treat as literal
					if (!BRACKET_NOTATION_ENABLED && name.indexOf('[') != -1) {
						_fill(this, name, value, true, scriptProteced, sameAsArray);
					}
					else {
						List<String> segments = parseFormUrlName(name);

						if (segments == null || segments.isEmpty()) {
							// Malformed brackets or no segments, treat as literal key
							_fill(this, name, value, true, scriptProteced, sameAsArray);
						}
						else {
							// Process segments into nested structure
							Struct parent = this;
							for (int j = 0; j < segments.size() - 1; j++) {
								parent = _fill(parent, segments.get(j), createRequestStruct(), false, scriptProteced, sameAsArray);
							}
							_fill(parent, segments.get(segments.size() - 1), value, true, scriptProteced, sameAsArray);
						}
					}
				}
				else {
					_fill(this, name, value, true, scriptProteced, sameAsArray);
				}
			}
		}
		finally {
			freezeJoinedValues(this);
		}
	}

	/**
	 * Parse form/URL parameter name with bracket notation into segments.
	 * Examples:
	 *   user[name] -> ["user", "name"]
	 *   user[address][city] -> ["user", "address", "city"]
	 *   user.address[city] -> ["user", "address", "city"]
	 *   tags[] -> ["tags[]"]
	 *   user[tags][] -> ["user", "tags[]"]
	 *   user.tags[] -> ["user", "tags[]"]
	 *   user[]name -> ["user", "name"]
	 *   tags[0][] -> ["tags", "0[]"] (tags is a struct, tags.0 an array)
	 *
	 * @param name The parameter name to parse
	 * @return List of segments, or null if malformed brackets detected
	 */
	private static List<String> parseFormUrlName( String name ) {
		List<String> segments = new ArrayList<>();
		int len = name.length();
		int start = 0;
		boolean inBracket = false;

		for (int i = 0; i < len; i++) {
			char c = name.charAt(i);

			if (c == '[') {
				// Save segment before bracket (skip empty segments)
				if (i > start) {
					segments.add(name.substring(start, i));
				}
				inBracket = true;
				start = i + 1;
			}
			else if (c == ']') {
				if (!inBracket) {
					// Closing bracket without opening - malformed
					return null;
				}
				// Save segment inside brackets (skip empty []; a trailing [] is restored below)
				if (i > start) {
					segments.add(name.substring(start, i));
				}
				inBracket = false;
				start = i + 1;
			}
			else if (c == '.' && !inBracket) {
				// Save segment before dot (skip empty segments)
				if (i > start) {
					segments.add(name.substring(start, i));
				}
				start = i + 1;
			}
		}

		// Check for unclosed brackets
		if (inBracket) {
			return null;
		}

		// Add final segment if exists (skip empty trailing segments)
		if (start < len) {
			segments.add(name.substring(start, len));
		}

		// tags[], user[tags][] and user.tags[] end with an empty [] that the loop skips.
		// Put that marker back on the previous segment so _fill() still creates an array.
		// Empty brackets that are not trailing (user[]name) stay skipped.
		if (!segments.isEmpty() && name.endsWith("[]")) {
			int last = segments.size() - 1;
			String segment = segments.get(last);
			if (!segment.endsWith("[]")) {
				segments.set(last, segment + "[]");
			}
		}

		return segments;
	}

	/**
	 * creates the struct used for a field name that contains dots (e.g. "user.name"), the URL and Form
	 * scope return a struct that tracks the origin of the data
	 */
	protected CastableStruct createRequestStruct() {
		return new CastableStruct(Struct.TYPE_LINKED);
	}

	private Struct _fill(final Struct parent, String name, Object value, boolean isLast, boolean scriptProteced, boolean sameAsArray) {
		Object curr;
		boolean isArrayDef = false;
		Collection.Key key = KeyImpl.init(name);

		// script protect
		if (scriptProteced && value instanceof String) {
			value = ScriptProtect.translate((String) value);
		}

		if (name.length() > 2 && name.endsWith("[]")) {
			isArrayDef = true;
			name = name.substring(0, name.length() - 2);
			key = KeyImpl.init(name);
			curr = parent.get(key, null);
		}
		else {
			curr = parent.get(key, null);
		}

		if (curr == null) {
			if (isArrayDef) {
				Array arr = new ArrayImpl();
				arr.appendEL(value);
				parent.setEL(key, arr);
			}
			else parent.setEL(key, value);
		}
		else if (curr instanceof Array) {
			Array arr = ((Array) curr);
			arr.appendEL(value);
		}
		else if (curr instanceof CastableStruct) {
			if (isLast) ((CastableStruct) curr).setValue(value);
			else return (Struct) curr;

		}
		else if (curr instanceof Struct) {
			if (isLast) parent.setEL(key, value);
			else return (Struct) curr;
		}
		else if (curr instanceof CharSequence) { // String or StringBuilder used while joining repeats
			if (isArrayDef) {
				Array arr = new ArrayImpl();
				arr.appendEL(curr.toString());
				arr.appendEL(value);
				parent.setEL(key, arr);
			}
			else if (value instanceof Struct) {
				parent.setEL(key, value);
			}
			else {
				if (sameAsArray) {
					Array arr = new ArrayImpl();
					arr.appendEL(curr.toString());
					arr.appendEL(value);
					parent.setEL(key, arr);
				}
				else {
					String v = Caster.toString(value, "");
					if (curr instanceof StringBuilder) {
						if (!StringUtil.isEmpty(v)) {
							((StringBuilder) curr).append(',').append(v);
						}
					}
					else {
						String c = curr.toString();
						if (StringUtil.isEmpty(c)) {
							parent.setEL(key, v);
						}
						else if (!StringUtil.isEmpty(v)) {
							StringBuilder sb = new StringBuilder(c.length() + 1 + v.length());
							sb.append(c).append(',').append(v);
							parent.setEL(key, sb);
						}
					}
				}
			}
		}
		if (!isLast) {
			return (Struct) value;
		}
		return null;
	}

	/**
	 * Repeated form/URL values are collected in a StringBuilder during _fill() so the join is linear.
	 * Replace those builders with the final comma-separated strings before the scope is visible.
	 */
	private void freezeJoinedValues(Struct s) {
		Collection.Key[] keys = s.keys();
		for (int i = 0; i < keys.length; i++) {
			Object v = s.get(keys[i], null);
			if (v instanceof StringBuilder) {
				s.setEL(keys[i], v.toString());
			}
			else if (v instanceof Struct) {
				freezeJoinedValues((Struct) v);
			}
		}
	}


	/*
	 * private String decode(Object value,String encoding) throws UnsupportedEncodingException { return
	 * URLDecoder.decode(new
	 * String(Caster.toString(value,"").getBytes("ISO-8859-1"),encoding),encoding); }
	 */

	@Override
	public boolean isInitalized() {
		return isInit;
	}

	@Override
	public void initialize(PageContext pc) {
		isInit = true;
	}

	@Override
	public void release(PageContext pc) {
		clear();
		isInit = false;
	}

	/**
	 * @return Returns the id.
	 */
	public int _getId() {
		return id;
	}

	/**
	 * display name for dump
	 * 
	 * @param dspName
	 */
	protected void setDisplayName(String dspName) {
		this.dspName = dspName;
	}

	@Override
	public int getType() {
		return type;
	}

	@Override
	public String getTypeAsString() {
		return name;
	}

}