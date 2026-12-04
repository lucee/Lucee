component {
	this.name = "LDEV7079-" & ( form.scene ?: "default" );
	param name="form.scene" default="default";

	switch ( form.scene ) {
		case "open":
			this.xmlFeatures = {
				"secure": false,
				"disallowDoctypeDecl": false,
				"externalGeneralEntities": true
			};
			break;
		case "schemas":
			this.xmlFeatures = {
				"secure": false
			};
			break;
	}
}
