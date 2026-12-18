package com.broadcom.aiops.field.oiconn.normalize;

import java.util.*;
import java.util.regex.*;

import org.slf4j.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

public class Mapping {
	static Logger logger = LoggerFactory.getLogger(Mapping.class);

	private ValueMapOper oper;
    private String operStr;
    private String inval;
    private String outval;
    private Pattern pattern;

    // Getters and setters
    public ValueMapOper getOper() { return oper; }
    public void setOper(String oper) { this.operStr = oper; }
    public String getInval() { return inval; }
    public void setInval(String inval) { this.inval = inval; }
    public String getOutval() { return outval; }
    public void setOutval(String outval) { this.outval = outval; }
    
    public void validate() throws InvalidConfigurationException {
    	try {
    		oper = ValueMapOper.valueOf( operStr.toUpperCase() );
    	}
    	catch ( Exception ex ) {
    		throw new InvalidConfigurationException( "Valid values for oper are 'equals', 'contains', and 'matches'" );
    	}
    	
    	if ( oper == ValueMapOper.MATCHES )
    		pattern = Pattern.compile( inval );
    }
    
    public boolean checkMatch( String compareVal ) {
    	boolean retval = false;

    	if ( compareVal == null )
    		return false;
    	
    	switch ( oper ) {
    	case EQUALS: 
    		retval = compareVal.equalsIgnoreCase( inval );
    		break;
    	case CONTAINS:
    		retval = compareVal.contains( inval );
    		break;
    	case MATCHES:
    		Matcher m = pattern.matcher( compareVal );
    		retval = m.matches();
    	}
    	
    	return retval;
    }
}
 
