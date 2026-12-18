component extends="Base" implements="IFace" accessors="true" hint="LDEV-7149" {
	request.LDEV7149_bodyRuns.append( "Body" );
	echo( "body output" );

	property name="foo" type="string" default="bar";

	function doIt() {}

	private string function priv() {
		return "";
	}

	static function staticFn() {
		return "static";
	}
}
