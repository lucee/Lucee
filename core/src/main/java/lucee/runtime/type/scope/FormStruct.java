package lucee.runtime.type.scope;

/**
 * Struct created by the Form scope from a field name that contains dots
 */
public final class FormStruct extends RequestStruct {

	private static final long serialVersionUID = 6157046861427513934L;

	@Override
	public String getLabel() {
		return "Form Struct";
	}

	@Override
	protected RequestStruct newInstance() {
		return new FormStruct();
	}
}
