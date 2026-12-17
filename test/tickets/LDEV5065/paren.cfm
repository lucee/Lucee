<cfscript>
brad = 5;
res = {};
res.bif = len( ( brad = 4 ) );
res.brad1 = brad;
savecontent variable="res.dump" { writeOutput( ( brad = 7 ) ); }
res.brad2 = brad;
res.udf = _ldev5065_id( ( brad = 9 ) );
res.brad3 = brad;
function _ldev5065_id( a ) { return arguments.a; }
</cfscript>
