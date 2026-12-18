package com.ca.field.connector.normalize;

import java.util.*;

import org.apache.log4j.*;
import org.jdom2.*;

import com.ca.field.connector.config.*;

public class EnrichRule {

	static Logger logger = LogManager.getLogger( EnrichRule.class );
	
	String sourceId, lookupAttr;
	List<ColumnMap> columnMaps = new ArrayList<ColumnMap>();
	
	public EnrichRule( Element config ) throws InvalidConfigurationException  {
		sourceId = config.getAttributeValue( "sourceid" );
		lookupAttr = config.getAttributeValue( "lookupattr" );
		
		if ( sourceId == null || lookupAttr == null ) {
			throw new InvalidConfigurationException( "'sourceid' and 'lookupattr' are required for <Enrich>" );
		}
		
		// Add Column Maps
		for ( Element elem : config.getChildren( "ColumnMap" ) ) {
			ColumnMap colMap = new ColumnMap( elem );
			columnMaps.add( colMap );
		}
		
		
		logger.debug( "New enrichent rule created for source " + sourceId + " and attribute " + lookupAttr );
	}
	
	public void enrich( Map<String,String> map, Set<String> mappedAttrs ) {
		String lookupVal = map.get( lookupAttr );
		
		logger.trace( "Looking up " + lookupAttr + " = " + lookupVal + " in " + sourceId );
		if ( lookupVal != null ) {
			Map<String,String> tableRow = TableListener.getRow( sourceId, lookupVal );
			if ( tableRow == null )
				logger.info( "EnrichRule: Value " + lookupVal + " not found for attr " + lookupAttr + " in table " + sourceId );
			else
				for ( ColumnMap colMap : columnMaps ) 
					if ( colMap.applyColumnMap( tableRow, map ) ) 
						mappedAttrs.add( colMap.getToCol() );
			
		}
		
	}
}
