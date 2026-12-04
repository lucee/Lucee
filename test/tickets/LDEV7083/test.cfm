<cfscript>
	dir = getTempDirectory() & "ldev7083-" & createUUID() & "/";
	directoryCreate( dir );
	try {
		filePath = dir & "secret.txt";
		fileWrite( filePath, "SECRET-FILE-BODY" );

		ais = createAISession( "ldev7083-echo", "" );

		stringAsText = deserializeJSON( inquiryAISession( ais, [ filePath ] ) );
		structAsFile = deserializeJSON( inquiryAISession( ais, [ { path: filePath } ] ) );
		mixed = deserializeJSON( inquiryAISession( ais, [ "please read", filePath ] ) );
		binaryPart = deserializeJSON( inquiryAISession( ais, [ fileReadBinary( filePath ) ] ) );

		echo( serializeJSON( {
			"filePath": filePath,
			"stringAsText": stringAsText,
			"structAsFile": structAsFile,
			"mixed": mixed,
			"binaryPart": binaryPart
		} ) );
	}
	finally {
		if ( directoryExists( dir ) ) directoryDelete( dir, true );
	}
</cfscript>
