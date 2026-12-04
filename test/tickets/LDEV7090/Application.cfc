component {
	this.name = "LDEV7090_" & hash( getCurrentTemplatePath() );
	this.sameFormFieldsAsArray = false;
	this.sameURLFieldsAsArray = false;
	// the linear-join test sends 20000 fields, above the default LDEV-7091 parameter limit
	this.formMaxParameters = 0;
}
