component extends="Base" {
	request.bodyCount = ( request.bodyCount ?: 0 ) + 1;
	header name="X-Body-Count" value=request.bodyCount;

	remote string function txt() returnformat="plain" { return "hello"; }
	remote struct function data() returnformat="json" { return { "a": 1 }; }
	remote struct function secure() returnformat="json" secureJson=true { return { "a": 1 }; }
	remote string function noFormat() { return "hello"; }
	remote string function wrapped() returnformat="json" { return "not used"; }
}
