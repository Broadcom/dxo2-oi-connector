package com.ca.field.connector.config;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ValueMapEntry {
	String inmatch, outval;
	Pattern matchPattern;
	
	public ValueMapEntry( String _inmatch, String _outval ) {
		inmatch = _inmatch;
		outval = _outval;
		matchPattern = Pattern.compile( inmatch );
	}
	
	public boolean matches( String instr ) {
		Matcher m = matchPattern.matcher( instr );
		return m.matches();
	}
	
	public String getValue() {
		return outval;
	}
}
