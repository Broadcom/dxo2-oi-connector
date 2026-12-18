package com.ca.field.connector.normalize;

import java.util.regex.*;

import org.jdom2.*;

public class TransPattern {

	String regexStr;
	Pattern pattern;
	Matcher matcher;
	
	public TransPattern( Element elem ) {
		regexStr = elem.getAttributeValue( "regex" );
		
		pattern = Pattern.compile( regexStr );
	}
	
	String checkMatch( String inValue ) {
		matcher = pattern.matcher( inValue );
		
		if ( matcher.matches() )
			return matcher.group(1);
		else
			return null;
	}

}
