package com.broadcom.aiops.field.oiconn.normalize;

import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.annotation.*;

import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

public class ValueMap {
	static Logger logger = LoggerFactory.getLogger(ValueMap.class);

    private String inattr;
    private String outattr;
    private String defaultValue;
    private List<Mapping> mappings;

    // Getters and setters
    public String getInattr() { return inattr; }
    public void setInattr(String inattr) { this.inattr = inattr; }
    public String getOutattr() { return outattr; }
    public void setOutattr(String outattr) { this.outattr = outattr; }

    @JsonProperty("default")
    public String getDefaultValue() { return defaultValue; }
    @JsonProperty("default")
    public void setDefaultValue(String defaultValue) { this.defaultValue = defaultValue; }

    public List<Mapping> getMappings() { return mappings; }
    public void setMappings(List<Mapping> mappings) { this.mappings = mappings; }
    
    public String applyMapping( String inValue ) {
    	String retval = null;
    	
    	for ( Mapping mapping : mappings ) {
    		if ( mapping.checkMatch( inValue ) ) {
    			retval = mapping.getOutval();
    			break;
    		}
    	}
    	if ( retval == null )
    		retval = defaultValue;
    	
    	return retval;
    }
    
}
 
