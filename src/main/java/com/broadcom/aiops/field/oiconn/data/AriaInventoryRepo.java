package com.broadcom.aiops.field.oiconn.data;

import java.util.*;
import java.util.concurrent.*;

import org.slf4j.*;

import com.broadcom.aiops.field.utils.Utils;
import com.fasterxml.jackson.databind.JsonNode;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.OIIntegrator;
import com.broadcom.aiops.field.oiconn.config.*;

public class AriaInventoryRepo extends PolledInvRepo {
	static Logger logger = LoggerFactory.getLogger(AriaInventoryRepo.class);

	List<AriaInventoryItem> allItems = new ArrayList<AriaInventoryItem>();
	List<TASRelationship> allRels = new ArrayList<TASRelationship>();
	static Map<String,AriaInventoryItem> allItemsById = new HashMap<String,AriaInventoryItem>();
	static Map<String,Map<String,AriaInventoryItem>> itemsByMdrType = new ConcurrentHashMap<String,Map<String,AriaInventoryItem>>();
	
	float ttlDays = 1.0f;
	int invBatchSize = 1000;
	
	public AriaInventoryRepo( ConsumerConfig cfg, String product ) {
		super( cfg, product );
	}
	
	public AriaInventoryItem add( String mdrType, String id, String name, JsonNode itemObj ) throws InvalidDataException {
		AriaInventoryItem inv = new AriaInventoryItem( mdrType, id, name, itemObj );
		
		allItems.add( inv );
		
		Map<String,AriaInventoryItem> typeItems = itemsByMdrType.get( mdrType );
		if ( typeItems == null ) {
			typeItems = new ConcurrentHashMap<String,AriaInventoryItem>();
			itemsByMdrType.put( mdrType, typeItems );
		}
		typeItems.put( id, inv );
		
		allItemsById.put( id, inv );
		
		if ( consumerCfg.logPayloads() ) 
			payloadLogger.info( inv.getJson() );			
		
		return inv;
	}
	
	public void addRelMdr( String sourceId, String targetId, String semantic ) {
		AriaInventoryItem sourceItem = getByMdrId( sourceId );
		AriaInventoryItem targetItem = getByMdrId( targetId );
		
		if ( sourceItem == null || targetItem == null ) {
			logger.error( "Soruce or target item not found - unable to add relationship" );
			return;
		}

		logger.debug( "Attempting to add " + semantic + " relationship from " + sourceItem.getName() + " to " + targetItem.getName() );
		
		TASVertex sourceVertex = sourceItem.getVertex();
		TASVertex targetVertex = targetItem.getVertex();
		
		if ( sourceVertex == null || targetVertex == null ) {
			logger.error( "Source or target vertex not initialized - unable to add relationship" );
			return;
		}
		
		logger.debug( "Source: " + sourceVertex + ", Target: " );
		addRel( sourceVertex, targetVertex, semantic );
	}

	public void addRel( TASVertex source, TASVertex target, String semantic ) {
		TASRelationship rel = new TASRelationship( source, target, semantic );
		logger.info( "Adding " + semantic + " relationship from " + source.getName() + " to " + target.getName() );
		allRels.add( rel );
	}
	
	public Collection<AriaInventoryItem> getByMdrType( String mdrType ) {
		Map<String,AriaInventoryItem> typeMap = itemsByMdrType.get( mdrType );
		Collection<AriaInventoryItem> retval = new ArrayList<AriaInventoryItem>();
		
		if ( typeMap != null )
			retval = typeMap.values();
		
		return retval; 
	}
	
	public Collection<? extends PolledInvItem> getAllByType( String mdrType ) {
		return getByMdrType( mdrType );
	}
	
	public AriaInventoryItem getByMdrId( String id ) {
		return allItemsById.get( id );
	}
	
	public PolledInvItem getItem( String type, String key ) {
		return allItemsById.get( key );
	}
	
	public PolledInvItem addItem( String mdrType, JsonNode node ) throws InvalidDataException {
		//TODO Fix this when we refactor
		return null;
	}
	
	public void postRelsToTAS() {
		
		if ( OIIntegrator.getInstance().getConfig().isPostOk() ) {
			//boolean success = OIUtils.postRelsToTAS( allRels, 1.0f, true );
			TASDocument doc = new TASDocument( ttlDays );
			for ( TASRelationship rel : allRels )
				doc.addRel( rel );
			
			boolean success = postTASDoc( doc );
			
			if ( success ) 
				logger.info( "Posted " + allRels.size() + " to TAS" );
			else
				logger.error( "Error posting relationships to TAS" );
		}
		else
			logger.info( "Posting to OI disabled" );
	}
	
	public boolean postInvToTAS() {
		List<TASVertex> vertices = new ArrayList<TASVertex>();
		
		for ( AriaInventoryItem item : allItems )
			vertices.add( item.getVertex() );
		
		return postInvToTAS( vertices );
	}
	
	public boolean postInvToTAS( List<TASVertex> vertices ) {
		boolean retval = true;
		
		int batchCnt = 0, numBatches = 0;
		
		if ( OIIntegrator.getInstance().getConfig().isPostOk() ) {
			
			// Post Vertices to OI TAS
			TASDocument tasdoc = new TASDocument( ttlDays );
			for ( TASVertex v : vertices ) {
				tasdoc.addVertex( v );
				++batchCnt;
				
				if ( batchCnt % invBatchSize == 0 ) {
					++numBatches;
					
					retval = postTASDoc( tasdoc );
					tasdoc = new TASDocument( ttlDays );
					if ( !retval )
						break;
				}
			}
		
			if ( retval && batchCnt % invBatchSize != 0 )
				retval = postTASDoc( tasdoc );
		}
		else
			logger.info( "Posting to OI disabled" );
			
		return retval;
	}
	
	private boolean postTASDoc( TASDocument doc ) {
		BlockingQueue<TASDocument> ingestQ = OIIntegrator.getInstance().getTASIngestQ();
		boolean retval = true;
		
		try {
			while ( !ingestQ.offer( doc, 10, TimeUnit.SECONDS ) ) {
				logger.warn( "Waiting for ingestion queue" );
			}
			logger.debug( "Added batch to TAS ingestion queue" );
		}
		catch ( InterruptedException ex ) {
			retval = false;
		}

		return retval;
	}

}
 
