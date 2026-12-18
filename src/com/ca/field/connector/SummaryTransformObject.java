package com.ca.field.connector;

import java.util.regex.*;

import org.jdom2.*;

import com.ca.field.connector.config.InvalidConfigurationException;

public class SummaryTransformObject {
	
	Matcher matcher;
	Pattern pattern;
	String replacePattern;
	
	public SummaryTransformObject( Element rule ) {
		String patternTxt = rule.getAttributeValue( "pattern" );
		if ( patternTxt == null )
			throw new InvalidConfigurationException( "'pattern' missing from transform rule" );
		
		replacePattern = rule.getAttributeValue( "replace" );
		if ( replacePattern == null )
			throw new InvalidConfigurationException( "'replace' missing from transform rule" );
		
		pattern = Pattern.compile( patternTxt );
	}

	public String transform( String input ) {
		matcher = pattern.matcher( input );
		
		if ( matcher.matches() )
			return matcher.replaceFirst( replacePattern );
		else
			return null;
	}
	
}
