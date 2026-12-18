package com.ca.field.connector.normalize;

import java.util.*;
import java.util.regex.*;

import org.jdom2.*;
import org.apache.log4j.*;

import com.ca.field.connector.config.*;

public class FormatRule {

	static Logger logger = LogManager.getLogger( FormatRule.class );
	
	static Pattern attrPattern = Pattern.compile( "\\$\\{([ \\w\\.\\-]+?)\\}" );
	
	String outattr, pattern;
	
	public FormatRule( Element config ) throws InvalidConfigurationException  {
		outattr = config.getAttributeValue( "outattr" );
		pattern = config.getAttributeValue( "pattern" );
		
		if ( outattr == null || pattern == null ) 
			throw new InvalidConfigurationException( "Format rule - 'outattr' and 'pattern' attributes are required" );
		
		// Translate \r and \n in pattern
		//pattern = pattern.replaceAll( "\\n", "&#10;" ).replaceAll( "\\r", "&#13;" );

		
	}

	public void applyFormat( Map<String,String> map ) {
		
		logger.trace( "Applying format for " + outattr );
		
		Matcher m = attrPattern.matcher( pattern );
		StringBuffer newstr = new StringBuffer();
		
		if ( m.find() ) {
			while ( !m.hitEnd() ) {
				String attrName = m.group(1);
				logger.trace( "Translating " + attrName );
				String newVal = map.get( attrName );
				if ( newVal == null )
					newVal = m.group();
				m.appendReplacement( newstr, Matcher.quoteReplacement(newVal) );
				m.find();
			};
			m.appendTail( newstr );
			
			logger.trace( "Formatted string for '" + outattr + "' = '" + newstr.toString() );
			map.put( outattr, newstr.toString() );
		}
		else {
			map.put( outattr, pattern );
		}
	}
	
}
