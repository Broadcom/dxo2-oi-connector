package com.broadcom.aiops.field.oiconn.normalize;

import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.oiconn.config.RestCollectorUrl;
import com.broadcom.aiops.field.utils.*;

public class NormalizeConfig {
	
	public static Logger logger = LoggerFactory.getLogger( NormalizeConfig.class );

	Properties defaults = new Properties();
	NormalizationRule globalMappings = null;
	List<NormalizationRule> normalizationRules = new ArrayList<NormalizationRule>();
	
	public NormalizeConfig( JsonNode configRoot ) throws InvalidConfigurationException {
		ObjectNode defaultsObj = (ObjectNode) configRoot.get( "defaults" );
		if ( defaultsObj != null )
			defaults = Utils.getPropsFromJson( defaultsObj );

		ObjectMapper mapper = new ObjectMapper();

		JsonNode globalNode = configRoot.get( "global" );
		
		if ( globalNode != null && !(globalNode instanceof NullNode )) 
			globalMappings = mapper.convertValue( globalNode, NormalizationRule.class );
		
		JsonNode rulesNode = configRoot.get( "rules" );
		
		if ( rulesNode != null && !(rulesNode instanceof NullNode )) {
			ArrayNode rulesArr = (ArrayNode) configRoot.get( "rules" );
			if ( rulesArr == null )
				throw new InvalidConfigurationException( "Missing 'rules' in 'normalize' entry" );
			
			// Process rules
			normalizationRules = mapper.convertValue(rulesArr, mapper.getTypeFactory().constructCollectionType(List.class, NormalizationRule.class));
		}

		if ( globalMappings != null ) {
			globalMappings.initialize();
			globalMappings.setRuleName( "GLOBAL" );
			logger.info( "Initialized global mappings" );
		}
		
		for ( NormalizationRule rule : normalizationRules )
			rule.initialize();
		logger.info( "Added " + normalizationRules.size() + " normalization rules" );
	}

	public List<NormalizationRule> getRules() {
		return normalizationRules;
	}
	
	public NormalizationRule getGlobalMappings() {
		return globalMappings;
	}
}
