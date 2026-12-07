component {
	this.name = "LDEV7090_" & hash( getCurrentTemplatePath() );
	this.sameFormFieldsAsArray = false;
	this.sameURLFieldsAsArray = false;
	// the linear-join test sends 20000 fields, above the default form/URL parameter limit (LDEV-7091), so the app lifts it
	this.formMaxParameters = 0;
}
