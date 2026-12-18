package com.broadcom.aiops.field.oiconn.data;

import java.util.*;
import java.util.concurrent.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

import org.apache.logging.log4j.ThreadContext;
import org.slf4j.*;

public class PolledInvRepo implements IInvRepo {
	
	public static Logger logger = LoggerFactory.getLogger( PolledInvRepo.class );
	
	private Map<String,Map<String,PolledInvItem>> itemsByMdrType = new ConcurrentHashMap<String,Map<String,PolledInvItem>>();
	private String sourceProduct;
	protected ConsumerConfig consumerCfg;
	protected Logger payloadLogger;
	
	public PolledInvRepo( ConsumerConfig cfg, String product ) {
		consumerCfg = cfg;
		sourceProduct = product;
		if ( consumerCfg.logPayloads() ) {
			String consumerId = consumerCfg.getId();
			payloadLogger = LoggerFactory.getLogger( "invpayload." + consumerId );
			// Set thread context variable to be used by log4j to route to different log files
			ThreadContext.put( "consumerid", consumerId );
			payloadLogger.info( "Consumer payload logger initialized" );
		}
		
		logger.info( "Created Inventory Repo for source '" + product + "', Consumer '" + cfg.getId() + "'" );
	}

	public PolledInvItem addItem( String mdrType, JsonNode payload ) throws InvalidDataException {
		MdrInvType typeObj = MdrInvType.get( mdrType, sourceProduct );
		
		if ( typeObj == null ) {
			throw new InvalidDataException( "Type '" + mdrType + "' not registered for product " + sourceProduct );
		}
		
		PolledInvItem item = new PolledInvItem( sourceProduct, typeObj, payload, this );
		
		addToRepo( mdrType, item );
		
		return item;
	}
	
	public void addToRepo( String mdrType, PolledInvItem item ) {
		Map<String,PolledInvItem> itemMap = itemsByMdrType.get( mdrType );
		
		if ( itemMap == null ) {
			itemMap = new ConcurrentHashMap<String,PolledInvItem>();
			itemsByMdrType.put( mdrType, itemMap );
		}
		
		PolledInvItem existingItem = itemMap.get( item.getKey() );
		if ( existingItem != null ) {
			logger.debug( "Item " + item.getName() + " already exists for type " + mdrType + " - updating" );
			existingItem.update( item );
		}
		else {
			logger.info( "Adding " + item.getName() + " of type " + mdrType );
			itemMap.put( item.getKey(), item );
		}
		
		if ( consumerCfg.logPayloads() ) 
			payloadLogger.info( item.getJson() );	
	}
	
	public PolledInvItem getItem( String mdrType, String key ) {
		PolledInvItem retval = null;
		
		if ( mdrType != null ) {
			Map<String,PolledInvItem> itemMap = itemsByMdrType.get( mdrType );
			if ( itemMap != null )
				retval = itemMap.get( key );
		}
		else
			logger.trace( "mdrType is null" );
		
		return retval;
	}
	
	public Collection<? extends PolledInvItem> getAllByType( String mdrType ) {
		Collection<PolledInvItem> retval = new ArrayList<PolledInvItem>();
		
		Map<String,PolledInvItem> typeMap = itemsByMdrType.get( mdrType );
		
		if ( typeMap != null )
			retval = typeMap.values();
		
		return retval;
	}
}
