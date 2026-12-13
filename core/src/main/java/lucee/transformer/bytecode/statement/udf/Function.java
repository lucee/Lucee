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
package lucee.transformer.bytecode.statement.udf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;

import lucee.commons.lang.CFTypes;
import lucee.commons.lang.StringUtil;
import lucee.commons.lang.compiler.JavaFunction;
import lucee.runtime.Component;
import lucee.runtime.exp.TemplateException;
import lucee.runtime.listener.AppListenerUtil;
import lucee.runtime.type.Array;
import lucee.runtime.type.ArrayImpl;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.FuncArgLite;
import lucee.runtime.type.FunctionArgument;
import lucee.runtime.type.FunctionArgumentImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.util.ComponentUtil;
import lucee.runtime.type.util.KeyConstants;
import lucee.transformer.Body;
import lucee.transformer.Context;
import lucee.transformer.Factory;
import lucee.transformer.Page;
import lucee.transformer.Position;
import lucee.transformer.TransformerException;
import lucee.transformer.bytecode.BytecodeContext;
import lucee.transformer.bytecode.ConstrBytecodeContext;
import lucee.transformer.bytecode.PageImpl;
import lucee.transformer.bytecode.statement.StatementBaseNoFinal;
import lucee.transformer.bytecode.util.ASMConstants;
import lucee.transformer.bytecode.util.ASMUtil;
import lucee.transformer.bytecode.util.ExpressionUtil;
import lucee.transformer.bytecode.util.InterruptHandlerInjector;
import lucee.transformer.bytecode.util.Types;
import lucee.transformer.cfml.evaluator.EvaluatorException;
import lucee.transformer.expression.ExprBoolean;
import lucee.transformer.expression.ExprInt;
import lucee.transformer.expression.ExprString;
import lucee.transformer.expression.Expression;
import lucee.transformer.expression.literal.LitBoolean;
import lucee.transformer.expression.literal.LitInteger;
import lucee.transformer.expression.literal.LitString;
import lucee.transformer.expression.literal.Literal;
import lucee.transformer.bytecode.literal.LitStringImpl;
import lucee.transformer.statement.Argument;
import lucee.transformer.statement.HasBody;
import lucee.transformer.statement.IFunction;
import lucee.transformer.statement.tag.Attribute;

public abstract class Function extends StatementBaseNoFinal implements Opcodes, IFunction, HasBody {

	// Scope variablesScope()
	static final Method VARIABLE_SCOPE = new Method("variablesScope", Types.VARIABLES, new Type[] {});
	// Scope variablesScope()
	static final Method GET_PAGESOURCE = new Method("getPageSource", Types.PAGE_SOURCE, new Type[] {});

	// Object set(String,Object)
	/*
	 * static final Method SET_STR = new Method( "set", Types.OBJECT, new
	 * Type[]{Types.STRING,Types.OBJECT} );
	 */

	static final Method SET_KEY = new Method("set", Types.OBJECT, new Type[] { Types.COLLECTION_KEY, Types.OBJECT });

	static final Method REG_UDF_KEY2 = new Method("registerUDF", Types.VOID, new Type[] { Types.COLLECTION_KEY, Types.UDF_PROPERTIES });
	static final Method REG_UDF_KEY3 = new Method("registerUDF", Types.VOID, new Type[] { Types.COLLECTION_KEY, Types.UDF_PROPERTIES, Types.PAGE_CONTEXT });
	static final Method REG_STATIC_UDF_KEY2 = new Method("registerStaticUDF", Types.VOID, new Type[] { Types.COLLECTION_KEY, Types.UDF_PROPERTIES });
	static final Method REG_STATIC_UDF_KEY3 = new Method("registerStaticUDF", Types.VOID, new Type[] { Types.COLLECTION_KEY, Types.UDF_PROPERTIES, Types.PAGE_CONTEXT });

	// private static final ExprString ANY = LitString.toExprString("any");

	// <init>(Page,FunctionArgument[],int String,String,boolean);
	private static final Type FUNCTION_ARGUMENT = Type.getType(FunctionArgument.class);
	private static final Type FUNCTION_ARGUMENT_IMPL = Type.getType(FunctionArgumentImpl.class);
	private static final Type FUNCTION_ARGUMENT_LIGHT = Type.getType(FuncArgLite.class);
	private static final Type FUNCTION_ARGUMENT_ARRAY = Type.getType(FunctionArgument[].class);

	protected static final Method INIT_UDF_IMPL_PROP1 = new Method("<init>", Types.VOID, new Type[] { Types.UDF_PROPERTIES });
	protected static final Method INIT_UDF_IMPL_PROP2 = new Method("<init>", Types.VOID, new Type[] { Types.PAGE_CONTEXT, Types.UDF_PROPERTIES });

	private static final Method INIT_UDF_PROPERTIES_STRTYPE = new Method("<init>", Types.VOID,
			new Type[] { Types.PAGE, Types.PAGE_SOURCE, Types.INT_VALUE, Types.INT_VALUE, FUNCTION_ARGUMENT_ARRAY, Types.INT_VALUE, Types.STRING, Types.STRING, Types.STRING,
					Types.BOOLEAN_VALUE, Types.INT_VALUE, Types.BOOLEAN, Types.STRING, Types.STRING, Types.STRING, Types.BOOLEAN, Types.BOOLEAN, Types.OBJECT, Types.INTEGER,
					Types.INT_VALUE, Types.STRUCT_IMPL });
	private static final Method INIT_UDF_PROPERTIES_SHORTTYPE = new Method("<init>", Types.VOID,
			new Type[] { Types.PAGE, Types.PAGE_SOURCE, Types.INT_VALUE, Types.INT_VALUE, FUNCTION_ARGUMENT_ARRAY, Types.INT_VALUE, Types.STRING, Types.SHORT_VALUE, Types.STRING,
					Types.BOOLEAN_VALUE, Types.INT_VALUE, Types.BOOLEAN, Types.STRING, Types.STRING, Types.STRING, Types.BOOLEAN, Types.BOOLEAN, Types.OBJECT, Types.INTEGER,
					Types.INT_VALUE, Types.STRUCT_IMPL });
	private static final Method INIT_UDF_PROPERTIES_SHORTTYPE_LIGHT = new Method("<init>", Types.VOID, new Type[] { Types.PAGE, Types.PAGE_SOURCE, Types.INT_VALUE, Types.INT_VALUE,
			FUNCTION_ARGUMENT_ARRAY, Types.INT_VALUE, Types.STRING, Types.SHORT_VALUE, Types.STRING, Types.BOOLEAN_VALUE, Types.INT_VALUE });

	// FunctionArgumentImpl(String name,String type,boolean required,int defaultType,String
	// dspName,String hint,StructImpl meta)
	private static final Method INIT_FAI_KEY1 = new Method("<init>", Types.VOID, new Type[] { Types.COLLECTION_KEY });
	private static final Method INIT_FAI_KEY3 = new Method("<init>", Types.VOID, new Type[] { Types.COLLECTION_KEY, Types.STRING, Types.SHORT_VALUE });
	private static final Method INIT_FAI_KEY4 = new Method("<init>", Types.VOID, new Type[] { Types.COLLECTION_KEY, Types.STRING, Types.SHORT_VALUE, Types.BOOLEAN_VALUE });
	private static final Method INIT_FAI_KEY5 = new Method("<init>", Types.VOID,
			new Type[] { Types.COLLECTION_KEY, Types.STRING, Types.SHORT_VALUE, Types.BOOLEAN_VALUE, Types.INT_VALUE });
	private static final Method INIT_FAI_KEY6 = new Method("<init>", Types.VOID,
			new Type[] { Types.COLLECTION_KEY, Types.STRING, Types.SHORT_VALUE, Types.BOOLEAN_VALUE, Types.INT_VALUE, Types.BOOLEAN_VALUE });
	private static final Method INIT_FAI_KEY7 = new Method("<init>", Types.VOID,
			new Type[] { Types.COLLECTION_KEY, Types.STRING, Types.SHORT_VALUE, Types.BOOLEAN_VALUE, Types.INT_VALUE, Types.BOOLEAN_VALUE, Types.STRING });
	private static final Method INIT_FAI_KEY8 = new Method("<init>", Types.VOID,
			new Type[] { Types.COLLECTION_KEY, Types.STRING, Types.SHORT_VALUE, Types.BOOLEAN_VALUE, Types.INT_VALUE, Types.BOOLEAN_VALUE, Types.STRING, Types.STRING });
	private static final Method INIT_FAI_KEY9 = new Method("<init>", Types.VOID, new Type[] { Types.COLLECTION_KEY, Types.STRING, Types.SHORT_VALUE, Types.BOOLEAN_VALUE,
			Types.INT_VALUE, Types.BOOLEAN_VALUE, Types.STRING, Types.STRING, Types.STRUCT_IMPL });
	private static final Method[] INIT_FAI_KEY = new Method[] { INIT_FAI_KEY1, INIT_FAI_KEY3, INIT_FAI_KEY4, INIT_FAI_KEY5, INIT_FAI_KEY6, INIT_FAI_KEY7, INIT_FAI_KEY8,
			INIT_FAI_KEY9 };
	private static final Method[] INIT_FAI_KEY_LIGHT = new Method[] { INIT_FAI_KEY1, INIT_FAI_KEY3, INIT_FAI_KEY4 };

	protected static final Method USE_JAVA_FUNCTION = new Method("useJavaFunction", Types.OBJECT, new Type[] { Types.PAGE, Types.STRING });
	protected static final Method REG_JAVA_FUNCTION = new Method("regJavaFunction", Types.VOID, new Type[] { Types.COLLECTION_KEY, Types.STRING });

	ExprString name;
	ExprString returnType;
	boolean returnTypeExplicit; // LDEV-6041: track if return type was explicitly specified
	ExprBoolean output;
	ExprBoolean bufferOutput;
	// ExprBoolean abstry=LitBoolean.FALSE;
	int access = Component.ACCESS_PUBLIC;
	boolean accessExplicit; // LDEV-6036: track if access modifier was explicitly specified
	ExprString displayName;
	ExprString hint;
	String rawDocblock; // raw docblock text for AST round-tripping
	String docblockDescription; // parsed description from docblock for annotations.description
	Body body;
	List<Argument> arguments = new ArrayList<Argument>();
	Map<String, Attribute> metadata; // inline attributes (not from docblock)
	Map<String, Attribute> annotations; // @tags from docblock
	ExprString returnFormat;
	ExprString description;
	ExprBoolean secureJson;
	ExprBoolean verifyClient;
	ExprInt localMode;
	// protected int localIndex = -1;
	Literal cachedWithin;
	private int loopInterruptInterval; // 0 if not set

	/** interval of the loopInterruptInterval attribute, 0 if not set */
	public final int getLoopInterruptInterval() {
		return loopInterruptInterval;
	}

	public final void setLoopInterruptInterval(int interval) {
		this.loopInterruptInterval = interval;
	}
	Expression sourceCachedWithin; // Original expression for AST fidelity (before evaluation)
	int modifier;
	protected JavaFunction jf;
	protected String rawJavaSource; // raw Java source for AST round-tripping
	// private final Root root;
	protected int index = -1;

	public Function(String name, int access, int modifier, String returnType, Body body, Position start, Position end) {
		super(body.getFactory(), start, end);
		this.name = body.getFactory().createLitString(name);
		this.access = access;
		this.modifier = modifier;
		// LDEV-6041: Track if return type was explicitly specified
		this.returnTypeExplicit = !StringUtil.isEmpty(returnType);
		if (this.returnTypeExplicit) this.returnType = body.getFactory().createLitString(returnType);
		else this.returnType = body.getFactory().createLitString("any");
		this.body = body;
		body.setParent(this);
		output = body.getFactory().TRUE();
		displayName = body.getFactory().EMPTY();
		hint = body.getFactory().EMPTY();
	}

	public Function(Expression name, Expression returnType, Expression returnFormat, Expression output, Expression bufferOutput, int access, Expression displayName,
			Expression description, Expression hint, Expression secureJson, Expression verifyClient, Expression localMode, Literal cachedWithin, int modifier, Body body,
			Position start, Position end) {
		super(body.getFactory(), start, end);

		this.name = body.getFactory().toExprString(name);
		this.returnType = body.getFactory().toExprString(returnType);
		this.returnFormat = returnFormat != null ? body.getFactory().toExprString(returnFormat) : null;
		this.output = body.getFactory().toExprBoolean(output);
		this.bufferOutput = bufferOutput == null ? null : body.getFactory().toExprBoolean(bufferOutput);
		this.access = access;
		this.description = description != null ? body.getFactory().toExprString(description) : null;
		this.displayName = body.getFactory().toExprString(displayName);
		this.hint = body.getFactory().toExprString(hint);
		this.secureJson = secureJson != null ? body.getFactory().toExprBoolean(secureJson) : null;
		this.verifyClient = verifyClient != null ? body.getFactory().toExprBoolean(verifyClient) : null;
		this.cachedWithin = cachedWithin;
		this.modifier = modifier;
		this.localMode = toLocalMode(localMode, null);
		this.body = body;
		body.setParent(this);

	}

	public void register(Page page) {
		index = page.addFunction(this);
	}

	public static ExprInt toLocalMode(Expression expr, ExprInt defaultValue) {
		int mode = -1;
		if (expr instanceof Literal) {
			String str = ((Literal) expr).getString();
			str = str.trim().toLowerCase();
			mode = AppListenerUtil.toLocalMode(str, -1);
		}
		if (mode == -1) return defaultValue;
		return expr.getFactory().createLitInteger(mode);
	}

	@Override
	public final void writeOut(Context context, int type) throws TransformerException {
		BytecodeContext bc = (BytecodeContext) context;

		// register(bc.getPage());
		bc.visitLine(getStart());
		_writeOut(bc, type);
		// Skip emitting end line - it causes bytecode position conflicts when multiple functions are
		// registered consecutively (function1 end collides with function2 start at same bytecode label).
		// The start position is sufficient for debugging and breakpoints.
	}

	@Override
	public final void _writeOut(BytecodeContext bc) throws TransformerException {
		// register(bc.getPage());
		_writeOut(bc, PAGE_TYPE_REGULAR);
	}

	public abstract void _writeOut(BytecodeContext bc, int pageType) throws TransformerException;

	public final void loadUDFProperties(BytecodeContext bc, int index, int type) {
		ConstrBytecodeContext constr = bc.getConstructor();
		// GeneratorAdapter cga = constr.getAdapter();
		GeneratorAdapter ga = bc.getAdapter();

		// store to construction method

		constr.addUDFProperty(this, index, index, type);
		/*
		 * cga.visitVarInsn(ALOAD, 0); cga.visitFieldInsn(GETFIELD, bc.getClassName(), "udfs",
		 * Types.UDF_PROPERTIES_ARRAY.toString()); cga.push(arrayIndex);
		 * createUDFProperties(constr,valueIndex,type); cga.visitInsn(AASTORE);
		 */

		// load in execution method
		ga.visitVarInsn(ALOAD, 0);
		ga.visitFieldInsn(GETFIELD, bc.getClassName(), "udfs", Types.UDF_PROPERTIES_ARRAY.toString());
		ga.push(index);
		ga.visitInsn(AALOAD);
	}

	public final void createUDFProperties(BytecodeContext bc, int index, int type) throws TransformerException {

		GeneratorAdapter adapter = bc.getAdapter();
		adapter.newInstance(Types.UDF_PROPERTIES_IMPL);
		adapter.dup();

		// Page
		adapter.loadThis();

		// PageSource
		if (type != TYPE_UDF) {
			adapter.loadThis();
			adapter.invokeVirtual(Types.PAGE, GET_PAGESOURCE);
		}
		else adapter.visitVarInsn(ALOAD, 1);

		// position
		adapter.push(getStart() == null ? 0 : getStart().line);
		adapter.push(getEnd() == null ? 0 : getEnd().line);

		// arguments
		createArguments(bc);
		// index
		adapter.push(index);
		// name
		ExpressionUtil.writeOutSilent(name, bc, Expression.MODE_REF);
		// return type
		short sType = ExpressionUtil.toShortType(returnType, false, CFTypes.TYPE_UNKNOW);
		if (sType == CFTypes.TYPE_UNKNOW) ExpressionUtil.writeOutSilent(returnType, bc, Expression.MODE_REF);
		else adapter.push(sType);

		// return format
		if (returnFormat != null) ExpressionUtil.writeOutSilent(returnFormat, bc, Expression.MODE_REF);
		else ASMConstants.NULL(adapter);

		// output
		ExpressionUtil.writeOutSilent(output, bc, Expression.MODE_VALUE);

		// access
		writeOutAccess(bc, access);

		boolean light = sType != -1;
		if (light && !bc.getFactory().EMPTY().equals(displayName)) light = false;
		ExprString effDescription = getEffectiveDescription();
		if (light && effDescription != null && !bc.getFactory().EMPTY().equals(effDescription)) light = false;
		if (light && !bc.getFactory().EMPTY().equals(hint)) light = false;
		if (light && secureJson != null) light = false;
		if (light && verifyClient != null) light = false;
		if (light && cachedWithin != null) light = false;
		if (light && bufferOutput != null) light = false;
		if (light && localMode != null) light = false;
		if (light && modifier != Component.MODIFIER_NONE) light = false;
		Map<String, Attribute> runtimeMeta = getRuntimeMetaData();
		if (light && PageImpl.hasMetaDataStruct(runtimeMeta, null)) light = false;
		if (light) {
			adapter.invokeConstructor(Types.UDF_PROPERTIES_IMPL, INIT_UDF_PROPERTIES_SHORTTYPE_LIGHT);
			return;
		}

		// buffer output
		if (bufferOutput != null) ExpressionUtil.writeOutSilent(bufferOutput, bc, Expression.MODE_REF);
		else ASMConstants.NULL(adapter);

		// displayName
		ExpressionUtil.writeOutSilent(displayName, bc, Expression.MODE_REF);// displayName;

		// description
		if (effDescription != null) ExpressionUtil.writeOutSilent(effDescription, bc, Expression.MODE_REF);// displayName;
		else adapter.push("");

		// hint
		ExpressionUtil.writeOutSilent(hint, bc, Expression.MODE_REF);// hint;

		// secureJson
		if (secureJson != null) ExpressionUtil.writeOutSilent(secureJson, bc, Expression.MODE_REF);
		else ASMConstants.NULL(adapter);

		// verify client
		if (verifyClient != null) ExpressionUtil.writeOutSilent(verifyClient, bc, Expression.MODE_REF);
		else ASMConstants.NULL(adapter);

		// cachedwithin
		if (cachedWithin != null) {
			cachedWithin.writeOut(bc, Expression.MODE_REF);
		}
		else ASMConstants.NULL(adapter);
		// adapter.push(cachedWithin<0?0:cachedWithin);

		// localMode
		if (localMode != null) ExpressionUtil.writeOutSilent(localMode, bc, Expression.MODE_REF);
		else ASMConstants.NULL(adapter);

		adapter.push(modifier);

		// meta
		PageImpl.createMetaDataStruct(bc, runtimeMeta, null);

		adapter.invokeConstructor(Types.UDF_PROPERTIES_IMPL, sType == -1 ? INIT_UDF_PROPERTIES_STRTYPE : INIT_UDF_PROPERTIES_SHORTTYPE);

	}

	public final void createFunction(BytecodeContext bc, int index, int type) throws TransformerException {

		if (this.jf != null) {
			GeneratorAdapter adapter = bc.getAdapter();
			bc.registerJavaFunction(jf);
			adapter.loadArg(0);
			adapter.checkCast(Types.PAGE_CONTEXT_IMPL);
			adapter.visitVarInsn(ALOAD, 0);
			adapter.push(jf.getClassName());
			adapter.invokeVirtual(Types.PAGE_CONTEXT_IMPL, USE_JAVA_FUNCTION);
		}
		else {
			// new UDF(...)
			GeneratorAdapter adapter = bc.getAdapter();
			Type t;
			if (TYPE_CLOSURE == type) t = Types.CLOSURE;
			else if (TYPE_LAMBDA == type) t = Types.LAMBDA;
			else t = Types.UDF_IMPL;
			adapter.newInstance(t);

			adapter.dup();

			adapter.loadArg(0);

			createUDFProperties(bc, index, type);

			adapter.invokeConstructor(t, INIT_UDF_IMPL_PROP2);
		}

	}

	private final void createArguments(BytecodeContext bc) throws TransformerException {
		// LDEV-4122: the same argument name cannot be used twice in a function
		Set<String> argNames = new HashSet<String>();
		for (Argument a: arguments) {
			if (a.getName() instanceof LitString) {
				String argName = ((LitString) a.getName()).getString();
				if (!argNames.add(argName.toLowerCase())) {
					String fn = !(this instanceof Closure || this instanceof Lambda) && name instanceof LitString ? ((LitString) name).getString() : null;
					throw new TransformerException(bc, "The argument [" + argName + "] is defined more than once" + (fn != null ? " in the function [" + fn + "]" : "")
							+ ", an argument name can only be used once", a.getName().getStart() != null ? a.getName().getStart() : getStart());
				}
			}
		}
		GeneratorAdapter ga = bc.getAdapter();
		ga.push(arguments.size());
		ga.newArray(FUNCTION_ARGUMENT);
		Argument arg;
		for (int i = 0; i < arguments.size(); i++) {
			arg = arguments.get(i);

			boolean canHaveKey = Factory.canRegisterKey(arg.getName());

			// CHECK if default values
			// type
			ExprString _strType = arg.getType();
			short _type = CFTypes.TYPE_UNKNOW;
			if (_strType instanceof LitString) {
				_type = CFTypes.toShortStrict(((LitString) _strType).getString(), CFTypes.TYPE_UNKNOW);
			}
			boolean useType = !canHaveKey || _type != CFTypes.TYPE_ANY;
			// boolean useStrType=useType && (_type==CFTypes.TYPE_UNDEFINED || _type==CFTypes.TYPE_UNKNOW ||
			// CFTypes.toString(_type, null)==null);

			// required
			ExprBoolean _req = arg.getRequired();
			boolean useReq = !canHaveKey || toBoolean(_req, null) != Boolean.FALSE;

			// default-type
			Expression _def = arg.getDefaultValueType(bc.getFactory());
			boolean useDef = !canHaveKey || toInt(_def, -1) != FunctionArgument.DEFAULT_TYPE_NULL;

			// pass by reference
			ExprBoolean _pass = arg.isPassByReference();
			boolean usePass = !canHaveKey || toBoolean(_pass, null) != Boolean.TRUE;

			// display-hint
			ExprString _dsp = arg.getDisplayName();
			boolean useDsp = !canHaveKey || !isLiteralEmptyString(_dsp);

			// hint
			ExprString _hint = arg.getHint();
			boolean useHint = !canHaveKey || !isLiteralEmptyString(_hint);

			// meta
			Map _meta = arg.getMetaData();
			boolean useMeta = !canHaveKey || (_meta != null && !_meta.isEmpty());
			int functionIndex = 7;
			if (!useMeta) {
				functionIndex--;
				if (!useHint) {
					functionIndex--;
					if (!useDsp) {
						functionIndex--;
						if (!usePass) {
							functionIndex--;
							if (!useDef) {
								functionIndex--;
								if (!useReq) {
									functionIndex--;
									if (!useType) {
										functionIndex--;
									}
								}
							}
						}
					}
				}
			}
			// write out arguments
			ga.dup();
			ga.push(i);

			// new FunctionArgument(...)
			ga.newInstance(canHaveKey && functionIndex < INIT_FAI_KEY_LIGHT.length ? FUNCTION_ARGUMENT_LIGHT : FUNCTION_ARGUMENT_IMPL);
			ga.dup();
			// name
			bc.getFactory().registerKey(bc, arg.getName(), false);

			// type
			if (functionIndex >= INIT_FAI_KEY.length - 7) {
				_strType.writeOut(bc, Expression.MODE_REF);
				bc.getAdapter().push(_type);
			}
			// required
			if (functionIndex >= INIT_FAI_KEY.length - 6) _req.writeOut(bc, Expression.MODE_VALUE);
			// default value
			if (functionIndex >= INIT_FAI_KEY.length - 5) _def.writeOut(bc, Expression.MODE_VALUE);
			// pass by reference
			if (functionIndex >= INIT_FAI_KEY.length - 4) _pass.writeOut(bc, Expression.MODE_VALUE);
			// display-name
			if (functionIndex >= INIT_FAI_KEY.length - 3) _dsp.writeOut(bc, Expression.MODE_REF);
			// hint
			if (functionIndex >= INIT_FAI_KEY.length - 2) _hint.writeOut(bc, Expression.MODE_REF);
			// meta
			if (functionIndex == INIT_FAI_KEY.length - 1) PageImpl.createMetaDataStruct(bc, _meta, null);

			if (functionIndex < INIT_FAI_KEY_LIGHT.length) ga.invokeConstructor(FUNCTION_ARGUMENT_LIGHT, INIT_FAI_KEY[functionIndex]);
			else ga.invokeConstructor(FUNCTION_ARGUMENT_IMPL, INIT_FAI_KEY[functionIndex]);

			ga.visitInsn(Opcodes.AASTORE);
		}
	}

	private final int toInt(Expression expr, int defaultValue) {
		if (expr instanceof LitInteger) {
			return ((LitInteger) expr).getInteger().intValue();
		}
		return defaultValue;
	}

	private final Boolean toBoolean(ExprBoolean expr, Boolean defaultValue) {
		if (expr instanceof LitBoolean) {
			return ((LitBoolean) expr).getBooleanValue() ? Boolean.TRUE : Boolean.FALSE;
		}
		return defaultValue;
	}

	private final boolean isLiteralEmptyString(ExprString expr) {
		if (expr instanceof LitString) {
			return StringUtil.isEmpty(((LitString) expr).getString());
		}
		return false;
	}

	private final void writeOutAccess(BytecodeContext bc, int access) {
		bc.getAdapter().push(access);
	}

	public final void addArgument(Factory factory, String name, String type, boolean required, Expression defaultValue) {
		addArgument(factory.createLitString(name), factory.createLitString(type), factory.createLitBoolean(required), defaultValue, factory.TRUE(), factory.EMPTY(),
				factory.EMPTY(), null);
	}

	public final void addArgument(Expression name, Expression type, Expression required, Expression defaultValue, ExprBoolean passByReference, Expression displayName,
			Expression hint, Map meta) {
		arguments.add(new Argument(name, type, required, defaultValue, passByReference, displayName, hint, meta));
	}

	/**
	 * LDEV-6041: Add an existing Argument directly (preserves typeExplicit flag)
	 */
	public final void addArgument(Argument arg) {
		arguments.add(arg);
	}

	/**
	 * @return the arguments
	 */
	public final List<Argument> getArguments() {
		return arguments;
	}

	/**
	 * @return the body
	 */
	@Override
	public final Body getBody() {
		return body;
	}

	public final void setMetaData(Map<String, Attribute> metadata) {
		this.metadata = metadata;
	}

	/**
	 * metadata used at runtime: docblock @tags (annotations) plus inline attributes, inline attributes
	 * win. The AST keeps both separate, the runtime behaves as before LDEV-5990.
	 */
	private Map<String, Attribute> getRuntimeMetaData() {
		if (annotations == null || annotations.isEmpty()) return metadata;
		Map<String, Attribute> merged = new HashMap<String, Attribute>(annotations);
		if (metadata != null) merged.putAll(metadata);
		return merged;
	}

	/**
	 * LDEV-3899: the description of the function, an attribute (description="...") wins over a
	 * docblock tag (@description ...)
	 */
	private ExprString getEffectiveDescription() {
		if (description != null) return description;
		if (annotations != null) {
			for (Map.Entry<String, Attribute> entry: annotations.entrySet()) {
				if (!"description".equalsIgnoreCase(entry.getKey())) continue;
				Expression value = entry.getValue().getValue();
				if (value instanceof Literal) {
					String str = ((Literal) value).getString();
					if (str != null) return hint.getFactory().createLitString(str.trim());
				}
			}
		}
		return null;
	}

	public final void setAnnotations(Map<String, Attribute> annotations) {
		this.annotations = annotations;
	}

	public final void setHint(Factory factory, String hint) {
		this.hint = factory.createLitString(hint);
	}

	public final void setRawDocblock(String rawDocblock) {
		this.rawDocblock = rawDocblock;
	}

	public final void setDocblockDescription(String description) {
		this.docblockDescription = description;
	}

	public final void addAttribute(BytecodeContext bc, Attribute attr) throws TemplateException {
		String name = attr.getName().toLowerCase();
		// name
		if ("name".equals(name)) {
			// LDEV-2792: a closure or lambda has no name of its own, so the attribute can give it one
			if (this instanceof Closure || this instanceof Lambda) this.name = toLitString(bc, name, attr.getValue());
			else throw new TransformerException(bc, "Name cannot be defined twice", getStart());
		}
		else if ("returntype".equals(name)) {
			this.returnType = toLitString(bc, name, attr.getValue());
		}
		else if ("access".equals(name)) {

			LitString ls = toLitString(bc, name, attr.getValue());
			String strAccess = ls.getString();
			int acc = ComponentUtil.toIntAccess(strAccess, -1);
			if (acc == -1) throw new TransformerException(bc, "Invalid access type [" + strAccess + "], access types are (remote, public, package, private)", getStart());
			access = acc;

		}

		else if ("output".equals(name)) this.output = toLitBoolean(bc, name, attr.getValue());
		else if ("bufferoutput".equals(name)) this.bufferOutput = toLitBoolean(bc, name, attr.getValue());
		else if ("displayname".equals(name)) this.displayName = toLitString(bc, name, attr.getValue());
		else if ("hint".equals(name)) {
			this.hint = toLitString(bc, name, attr.getValue());
		}
		else if ("description".equals(name)) this.description = toLitString(bc, name, attr.getValue());
		else if ("returnformat".equals(name)) this.returnFormat = toLitString(bc, name, attr.getValue());
		else if ("securejson".equals(name)) this.secureJson = toLitBoolean(bc, name, attr.getValue());
		else if ("verifyclient".equals(name)) this.verifyClient = toLitBoolean(bc, name, attr.getValue());
		else if ("localmode".equals(name)) {
			Expression v = attr.getValue();
			if (v != null) {
				String str = ASMUtil.toString(bc, v, null);
				if (!StringUtil.isEmpty(str)) {
					int mode = AppListenerUtil.toLocalMode(str, -1);
					if (mode != -1) this.localMode = v.getFactory().createLitInteger(mode);
					else throw new TransformerException(bc, "Attribute [localMode] of the tag [Function], must be a literal value (modern, classic, true or false)", getStart());
				}
			}
		}
		else if ("cachedwithin".equals(name)) {
			try {
				this.sourceCachedWithin = attr.getValue(); // Preserve original for AST
				this.cachedWithin = ASMUtil.cachedWithinValue(attr.getValue());// ASMUtil.timeSpanToLong(attr.getValue());
			}
			catch (EvaluatorException e) {
				throw new TemplateException(e.getMessage());
			}
		}
		else if ("loopinterruptinterval".equals(name)) {
			Expression v = attr.getValue();
			int val = v instanceof Literal ? InterruptHandlerInjector.parseScoped((Literal) v) : 0;
			if (val == 0) throw new TransformerException(bc, "Attribute [loopInterruptInterval] of the function must be a constant integer of 1 or more", getStart());
			setLoopInterruptInterval(val);
		}
		else if ("modifier".equals(name)) {
			Expression val = attr.getValue();
			if (val instanceof Literal) {
				Literal l = (Literal) val;
				String str = StringUtil.emptyIfNull(l.getString()).trim();
				if ("abstract".equalsIgnoreCase(str)) modifier = Component.MODIFIER_ABSTRACT;
				else if ("final".equalsIgnoreCase(str)) modifier = Component.MODIFIER_FINAL;
			}
		}

		else {
			toLitString(bc, name, attr.getValue());// needed for testing
			if (metadata == null) metadata = new HashMap<String, Attribute>();
			metadata.put(attr.getName(), attr);
		}
	}

	private final LitString toLitString(BytecodeContext bc, String name, Expression value) throws TransformerException {
		ExprString es = value.getFactory().toExprString(value);
		if (!(es instanceof LitString)) {
			// Handle unquoted identifiers like access=remote - convert Variable to LitString
			// Preserve position from original expression for AST round-tripping (LDEV-6015)
			String str = ASMUtil.toString(bc, value, null);
			if (str != null) {
				return value.getFactory().createLitString(str, value.getStart(), value.getEnd());
			}
			throw new TransformerException(bc, "Value of attribute [" + name + "] must have a literal/constant value", getStart());
		}
		return (LitString) es;
	}

	private final LitBoolean toLitBoolean(BytecodeContext bc, String name, Expression value) throws TransformerException {
		ExprBoolean eb = value.getFactory().toExprBoolean(value);
		if (!(eb instanceof LitBoolean)) {
			// Handle unquoted identifiers like output=false - convert Variable to LitBoolean
			String str = ASMUtil.toString(bc, value, null);
			if (str != null) {
				if ("true".equalsIgnoreCase(str)) return value.getFactory().TRUE();
				if ("false".equalsIgnoreCase(str)) return value.getFactory().FALSE();
			}
			throw new TransformerException(bc, "Value of attribute [" + name + "] must have a literal/constant value", getStart());
		}
		return (LitBoolean) eb;
	}

	public void setJavaFunction(JavaFunction jf) {
		this.jf = jf;
	}

	public void setRawJavaSource(String rawJavaSource) {
		this.rawJavaSource = rawJavaSource;
	}

	public void setIndex(int index) {
		this.index = index;
	}

	public int getIndex() {
		return index;
	}

	// LDEV-6036: setter for tracking if access modifier was explicitly specified
	public void setAccessExplicit(boolean accessExplicit) {
		this.accessExplicit = accessExplicit;
	}

	public ExprString getName() {
		return name;
	}

	public void dump(Struct sct, String type) {
		super.dump(sct);
		sct.setEL(KeyConstants._type, type);

		// name
		{
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			name.dump(s);
			sct.setEL(KeyConstants._name, s);
		}
		// access
		String a = toAccess(access);
		if (a != null) {
			sct.setEL(KeyConstants._access, a);
		}
		// LDEV-6036: Add explicit flag to distinguish "function test()" from "public function test()"
		if (accessExplicit) {
			sct.setEL(KeyConstants._accessExplicit, Boolean.TRUE);
		}
		// modifier
		String m = toModifier(modifier);
		if (m != null) {
			sct.setEL(KeyConstants._modifier, m);
		}
		// returnType
		if (returnType != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			returnType.dump(s);
			// LDEV-6041: Add explicit flag to distinguish "function test()" from "any function test()"
			if (returnTypeExplicit) {
				s.setEL(KeyConstants._explicit, Boolean.TRUE);
			}
			sct.setEL(KeyConstants._returnType, s);
		}
		// returnFormat
		if (returnFormat != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			returnFormat.dump(s);
			sct.setEL(KeyConstants._returnFormat, s);
		}
		// output
		if (output != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			output.dump(s);
			sct.setEL(KeyConstants._output, s);
		}
		// bufferOutput
		if (bufferOutput != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			bufferOutput.dump(s);
			sct.setEL(KeyConstants._bufferOutput, s);
		}
		// displayName
		if (displayName != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			displayName.dump(s);
			sct.setEL(KeyConstants._displayName, s);
		}
		// description
		if (description != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			description.dump(s);
			sct.setEL(KeyConstants._description, s);
		}
		// docblock - raw docblock text for round-tripping
		if (rawDocblock != null) {
			sct.setEL("docblock", rawDocblock);
		}
		// annotations - docblock description + @tags from docblock (@return, @deprecated, etc.)
		if (docblockDescription != null || (annotations != null && !annotations.isEmpty())) {
			Struct annot = new StructImpl(Struct.TYPE_LINKED);
			// description from docblock first line(s)
			if (docblockDescription != null && !docblockDescription.isEmpty()) {
				annot.setEL(KeyConstants._description, docblockDescription);
			}
			// @tags from docblock
			if (annotations != null) {
				for (Map.Entry<String, Attribute> entry: annotations.entrySet()) {
					String key = entry.getKey();
					Attribute attr = entry.getValue();
					Expression val = attr.getValue();
					if (val instanceof Literal) {
						annot.setEL(key, ((Literal) val).getString());
					}
					else {
						Struct s = new StructImpl(Struct.TYPE_LINKED);
						val.dump(s);
						annot.setEL(key, s);
					}
				}
			}
			sct.setEL("annotations", annot);
		}
		// metadata - inline custom attributes (not from docblock)
		// Check if hint is from inline attribute (has quoteChar) vs docblock
		boolean hintFromInlineAttr = false;
		if (hint instanceof LitStringImpl) {
			LitStringImpl ls = (LitStringImpl) hint;
			hintFromInlineAttr = ls.getQuoteChar() != (char) 0;
		}
		if ((metadata != null && !metadata.isEmpty()) || hintFromInlineAttr) {
			Struct meta = new StructImpl(Struct.TYPE_LINKED);
			// Add inline hint to metadata if from attribute
			if (hintFromInlineAttr) {
				meta.setEL(KeyConstants._hint, ((LitString) hint).getString());
			}
			if (metadata != null) {
				for (Map.Entry<String, Attribute> entry: metadata.entrySet()) {
					String key = entry.getKey();
					Attribute attr = entry.getValue();
					Expression val = attr.getValue();
					if (val instanceof Literal) {
						meta.setEL(key, ((Literal) val).getString());
					}
					else {
						Struct s = new StructImpl(Struct.TYPE_LINKED);
						val.dump(s);
						meta.setEL(key, s);
					}
				}
			}
			sct.setEL(KeyConstants._metadata, meta);
		}
		// secureJson
		if (secureJson != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			secureJson.dump(s);
			sct.setEL(KeyConstants._secureJson, s);
		}
		// verifyClient
		if (verifyClient != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			verifyClient.dump(s);
			sct.setEL(KeyConstants._verifyClient, s);
		}
		// localMode
		if (localMode != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			localMode.dump(s);
			sct.setEL(KeyConstants._localMode, s);
		}
		// cachedWithin - use original expression if available for AST fidelity
		if (sourceCachedWithin != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			sourceCachedWithin.dump(s);
			sct.setEL(KeyConstants._cachedWithin, s);
		}
		else if (cachedWithin != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			cachedWithin.dump(s);
			sct.setEL(KeyConstants._cachedWithin, s);
		}

		// params
		Array params = new ArrayImpl(8, false); // Most functions have 0-3 params, no sync needed in compiler
		sct.setEL(KeyConstants._params, params);
		for (Argument arg: arguments) {
			Struct param = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			params.appendEL(param);

			// LDEV-6041: Add explicit flag to type if explicitly specified
			Expression typeExpr = arg.getType();
			if (typeExpr != null) {
				Struct typeStruct = new StructImpl(Struct.TYPE_LINKED);
				typeExpr.dump(typeStruct);
				if (arg.isTypeExplicit()) {
					typeStruct.setEL(KeyConstants._explicit, Boolean.TRUE);
				}
				param.setEL(KeyConstants._type, typeStruct);
			}
			set(param, arg.getName(), KeyConstants._name);
			set(param, arg.getRequired(), KeyConstants._required);
			set(param, arg.getDefaultValue(), KeyConstants._defaultValue);
			set(param, arg.getDisplayName(), KeyConstants._displayName);
			set(param, arg.getHint(), KeyConstants._hint);
		}

		// body
		if (body != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			body.dump(s);
			// For Java functions, include raw Java source for round-tripping
			if (rawJavaSource != null) {
				s.setEL(KeyConstants._raw, rawJavaSource);
			}
			sct.setEL(KeyConstants._body, s);
		}
	}

	private void set(Struct param, Expression expr, Key key) {
		if (expr != null) {
			Struct s = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			expr.dump(s);
			param.setEL(key, s);
		}
	}

	private String toModifier(int modifier) {
		if (Component.MODIFIER_ABSTRACT == modifier) return "ABSTRACT";
		if (Component.MODIFIER_FINAL == modifier) return "FINAL";
		if (Component.MODIFIER_NONE == modifier) return null;

		return null;
	}

	private static String toAccess(int access) {
		if (Component.ACCESS_PRIVATE == access) return "PRIVATE";
		if (Component.ACCESS_PACKAGE == access) return "PACKAGE";
		if (Component.ACCESS_PUBLIC == access) return "PUBLIC";
		if (Component.ACCESS_REMOTE == access) return "REMOTE";
		return null;
	}
}
