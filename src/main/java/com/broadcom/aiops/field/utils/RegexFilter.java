package com.broadcom.aiops.field.utils;

import java.util.*;
import java.util.regex.*;

public class RegexFilter {

	List<Pattern> patterns = new ArrayList<Pattern>();
	
	public RegexFilter( String patternList ) {
		String [] patternStrArr = null;
		if ( patternList != null )
			patternStrArr = patternList.split( "," );
		
		createPatterns( patternStrArr );
	}
	
	public RegexFilter( String[] patternStrings ) {
		createPatterns( patternStrings );
	}

	void createPatterns( String[] patternStrings ) {
		if ( patternStrings != null )
			for ( String str : patternStrings ) {
				patterns.add( Pattern.compile( str ) );
			}	
	}
	
	public void addPattern( String str ) {
		patterns.add( Pattern.compile( str ) );
	}
	
	public boolean matches( String inStr ) {
		boolean retval = false;
		
		// Return true if no patterns defined (no filter)
		if ( patterns.size() == 0 )
			retval = true;
		
		for ( Pattern p : patterns ) {
			if ( p.matcher( inStr ).find() ) {
				retval = true;
				break;
			}
		}
		
		return retval;
	}

}
