package com.ca.field.connector.snmp;

import java.util.*;
import org.jdom2.*;
import com.ca.field.connector.config.*;
import org.apache.log4j.*;

public class SNMPConfig {
	
	Logger logger = Logger.getLogger(getClass());
	
	Element configData;
	List<SNMPSource> sources = new ArrayList<SNMPSource>();
	
	public SNMPConfig( Element _configData ) {
		configData = _configData;
		parseConfig();
	}
	
	void parseConfig() throws InvalidConfigurationException {
		List<Element> rawSources = configData.getChildren( "SNMPSource" );
		
		for ( Element snmpdata : rawSources )
			sources.add( new SNMPSource( snmpdata ) );
	}
	
	SNMPSource getSource( String enterprise ) {
		logger.debug( "Searching for enterprise: " + enterprise );
		SNMPSource retval = null;
		
		if ( sources == null ) 
			logger.error( "No SNMP Sources found" );
		else 
			for ( SNMPSource source : sources ) 
				if ( source.getEntepriseOID() == null )
					logger.error( "Missing enterprise OID for source" );
				else
					if ( source.getEntepriseOID().startsWith( enterprise )) 
						return source;
		
		logger.debug( "Returning null" );
		
		return retval;
	}

}
