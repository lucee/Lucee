<cfset b = "c"><cfswitch expression="#b#"><cfcase value="a,b"><cfset res = "ab"></cfcase><cfcase value="c,B"><cfset res = "cb"></cfcase></cfswitch><cfoutput>#res#</cfoutput>
