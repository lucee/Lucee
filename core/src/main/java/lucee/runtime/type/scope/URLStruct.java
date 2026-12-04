package lucee.runtime.type.scope;

/**
 * Struct created by the URL scope from a field name that contains dots
 */
public final class URLStruct extends RequestStruct {

	private static final long serialVersionUID = -2318840497036355174L;

	@Override
	public String getLabel() {
		return "URL Struct";
	}

	@Override
	protected RequestStruct newInstance() {
		return new URLStruct();
	}
}
