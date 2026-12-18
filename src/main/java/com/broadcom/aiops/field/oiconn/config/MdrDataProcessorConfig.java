package com.broadcom.aiops.field.oiconn.config;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.broadcom.aiops.field.oiconn.data.DataCategory;
import com.broadcom.aiops.field.oiconn.data.MdrInvType;
import com.broadcom.aiops.field.oiconn.normalize.*;
import com.broadcom.aiops.field.utils.*;

public class MdrDataProcessorConfig {
	
	public static Logger logger = LoggerFactory.getLogger( MdrDataProcessorConfig.class );

	static final String[] rootFields = new String[] { "normalize" }; 
	static final String[] mdrTypeFields = new String[] { "typename", "keyattr", "nameattr" };
	
	DataCategory dataCat;
	String product;
	
	NormalizeConfig normCfg;
	
	public MdrDataProcessorConfig( String _product, DataCategory cat, JsonNode procRoot ) throws InvalidConfigurationException {
		
		String missingFields = Utils.validateNotNull( (ObjectNode) procRoot, rootFields );
		
		if ( !missingFields.isEmpty() )
			throw new InvalidConfigurationException( "Missing " + missingFields + " for " + cat + " processor" );
		
		product = _product;
		ObjectNode normalizeObj = (ObjectNode) procRoot.get( "normalize" );

		// Register Mdr Types
		ArrayNode mdrTypeArr = (ArrayNode) procRoot.get( "mdrtypes" );
		if ( mdrTypeArr != null ) {
			for ( Object o : mdrTypeArr ) {
				ObjectNode node = (ObjectNode) o;
				missingFields = Utils.validateNotNull( node, mdrTypeFields );
				if ( !missingFields.isEmpty() )
					logger.warn( "Missing " + missingFields + " for mdrtype - skipping" );
				else {
					boolean prodInKey = Utils.parseBoolean( Utils.getJsonProperty( node, "productInTasKey", "true" ), true );
					MdrInvType.register( node.get( "typename" ).asText(), product, node.get( "keyattr" ).asText(), node.get( "nameattr" ).asText(), prodInKey );
				}
			}
		}
		
		normCfg = new NormalizeConfig( normalizeObj );
	}
	
	public NormalizeConfig getNormalizer() {
		return normCfg;
	}

}
