package com.broadcom.aiops.field.oiconn.config;

import java.util.*;

import org.slf4j.*;

import com.broadcom.aiops.field.oiconn.rest.*;
import com.broadcom.aiops.field.oiconn.rest.pagination.APaginationScheme;
import com.broadcom.aiops.field.oiconn.rest.pagination.PaginationScheme;
import com.broadcom.aiops.field.oiconn.data.DataCategory;
import com.broadcom.aiops.field.oiconn.data.MdrInvType;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.*;

public class RestDataSourceConfig extends DataSourceConfig {

	static Logger logger = LoggerFactory.getLogger( RestDataSourceConfig.class );
	
	static final String[] collectorFields = new String[] { "urlid", "mdrtype", "resultArr" };

	Map<String,RestCollectorUrl> urlMap = new HashMap<String,RestCollectorUrl>();
	APaginationScheme paginationScheme = null;
	Map<DataCategory, List<CollectorConfig>> collectorsByCategory = new HashMap<DataCategory, List<CollectorConfig>>();
	
	public RestDataSourceConfig( ConsumerConfig config ) throws InvalidConfigurationException {
		super( config );
	}

	@Override
	protected void loadConfig() throws InvalidConfigurationException {
		super.loadConfig();
		
		ObjectMapper mapper = new ObjectMapper();
		
		ArrayNode urlArr = (ArrayNode) configRoot.get( "urls" );
		
		if ( urlArr == null )
			throw new InvalidConfigurationException ( "Missing urls section" );
		
		try {
			List<RestCollectorUrl> urls = mapper.convertValue(urlArr, mapper.getTypeFactory().constructCollectionType(List.class, RestCollectorUrl.class));
			for ( RestCollectorUrl url : urls ) { 
				urlMap.put( url.getId(), url );
				logger.debug( "Added url " + url.getId() );
			}
		}
		catch ( Exception ex ) {
			logger.error( "Error parsing configuration - " + ex.getMessage() );
			throw new InvalidConfigurationException( "Configuration error ", ex );
		}
		
		ObjectNode pgNode = (ObjectNode) configRoot.get( "pagination" );
		// Get Pagination scheme instance if necessary
		try {
			if ( pgNode != null ) {
				String schemeName = pgNode.get( "scheme" ).asText();
				paginationScheme = PaginationScheme.createPaginationScheme( schemeName, (ObjectNode) pgNode.get( "settings" ) );
				logger.info( "Loaded pagination scheme '" + schemeName + "'" );
			}
			else
				logger.warn( "'pagination' entry not found - pagination will not be supported" );
		}
		catch ( Exception ex ) {
			throw new InvalidConfigurationException( "Error parsing pagination scheme ", ex );
		}

		// Parse collect: blocks per data category and store by category
		for ( DataCategory cat : DataCategory.values() ) {
			JsonNode catNode = configRoot.get( cat.toString().toLowerCase() );
			if ( catNode == null )
				continue;
			ArrayNode collectArr = (ArrayNode) catNode.get( "collect" );
			if ( collectArr == null )
				continue;
			List<CollectorConfig> collectors = new ArrayList<CollectorConfig>();
			for ( JsonNode o : collectArr ) {
				ObjectNode node = (ObjectNode) o;
				String missingFields = Utils.validateNotNull( node, collectorFields );
				if ( !missingFields.isEmpty() )
					throw new InvalidConfigurationException( "Missing " + missingFields + " for collect entry in " + cat );
				CollectorConfig collector = new CollectorConfig( node );
				if ( MdrInvType.get( collector.getMdrType(), product ) == null )
					throw new InvalidConfigurationException( "MdrType " + collector.getMdrType() + " is not registered for " + product );
				collector.initFilter( consCfg );
				collectors.add( collector );
			}
			collectorsByCategory.put( cat, collectors );
			logger.info( "Loaded " + collectors.size() + " collector(s) for " + cat );
		}
	}
	
	public List<CollectorConfig> getCollectorsForCategory( DataCategory cat ) {
		List<CollectorConfig> collectors = collectorsByCategory.get( cat );
		return ( collectors != null ) ? collectors : Collections.emptyList();
	}

	public RestCollectorUrl getUrl( String urlId ) {
		return urlMap.get( urlId );
	}
	
	public boolean hasPagination() {
		return ( paginationScheme != null );
	}
	
	public APaginationScheme getPaginationScheme() {
		return paginationScheme;
	}
}
