package com.broadcom.aiops.field.oiconn.normalize;

import java.util.*;
import java.util.regex.*;

import org.slf4j.*;
import com.fasterxml.jackson.databind.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;


public class FormatRule {
	static Logger logger = LoggerFactory.getLogger(FormatRule.class);

	static Pattern attrPattern = Pattern.compile( "\\$\\{([ \\w\\.\\-]+?)\\}" );
	
	String destAttr, pattern;
	
	public FormatRule( JsonObject config ) throws InvalidConfigurationException  {
		destAttr = config.get( "destAttr" );
		pattern = config.get( "pattern" );
		
		if ( destAttr == null || pattern == null ) 
			throw new InvalidConfigurationException( "Format rule - 'destAttr' and 'pattern' attributes are required" );
		
		// Translate \r and \n in pattern
		//pattern = pattern.replaceAll( "\\n", "&#10;" ).replaceAll( "\\r", "&#13;" );		
	}

	public void applyFormat( Map<String,String> map ) {
		
		logger.trace( "Applying format for " + destAttr );
		
		Matcher m = attrPattern.matcher( pattern );
		StringBuffer newstr = new StringBuffer();
		
		if ( m.find() ) {
			while ( !m.hitEnd() ) {
				String attrName = m.group(1);
				String newVal = map.get( attrName );
				if ( newVal == null )
					newVal = m.group();
				m.appendReplacement( newstr, Matcher.quoteReplacement(newVal) );
				m.find();
			};
			m.appendTail( newstr );
			
			logger.trace( "Formatted string for '" + destAttr + "' = '" + newstr.toString() );
			map.put( destAttr, newstr.toString() );
		}
		else {
			map.put( destAttr, pattern );
		}
	}
	
}
