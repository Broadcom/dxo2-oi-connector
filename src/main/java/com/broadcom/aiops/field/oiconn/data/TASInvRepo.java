package com.broadcom.aiops.field.oiconn.data;

import java.util.*;
import java.util.concurrent.*;

import org.slf4j.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;


public class TASInvRepo {
	static Logger logger = LoggerFactory.getLogger(TASInvRepo.class);

	private Map<String,Map<String,TASVertex>> verticesByType = new ConcurrentHashMap<String,Map<String,TASVertex>>();
	
	private Map<String,TASVertex> verticesByVertexId = new ConcurrentHashMap<String,TASVertex>();
	private Map<String,TASRepoItem> itemsByVertexId = new ConcurrentHashMap<String,TASRepoItem>();
	private Map<String,Set<TASRepoItem>> itemsByMdrType = new ConcurrentHashMap<String,Set<TASRepoItem>>();
	private Map<String,Set<TASRepoItem>> itemsByVertexType = new ConcurrentHashMap<String,Set<TASRepoItem>>();
	
	private String sourceProduct;

	public TASInvRepo() {
		// TODO Auto-generated constructor stub
	}
	
	public void addToRepo( TASVertex vertex, PolledInvItem item ) {
		
		//TODO Need to add logic to clean up potential orphans when we're updating instead of adding
		
		String vertexId = vertex.getId();
		
		TASRepoItem repoItem = getByVertexId( vertexId );
		if ( repoItem == null ) {
			logger.info( "Adding " + vertexId + " to TAS repo" );
			repoItem = new TASRepoItem( vertex, item );
			itemsByVertexId.put( vertexId, repoItem );
		}
		else {
			logger.info( "Vertex already exists in repo - updating" );
			repoItem.setVertex( vertex );
			repoItem.setPolledItem( item );
		}
		
		if ( item != null )
			item.setVertex( vertex );

		// Add to vertex id map
		verticesByVertexId.put( vertexId, vertex );

		// Update Vertex Type Set
		String type = vertex.getAttr( "type" );
		Set<TASRepoItem> itemSet = itemsByVertexType.get( type );
		if ( itemSet == null ) {
			itemSet = ConcurrentHashMap.newKeySet();
			itemsByVertexType.put( type, itemSet );
		}
		itemSet.add( repoItem );
		

		// Update InvType Set
		String mdrType = item.getMdrType();
		itemSet = itemsByMdrType.get( mdrType );
		if ( itemSet == null ) {
			itemSet = ConcurrentHashMap.newKeySet();
			itemsByMdrType.put( mdrType, itemSet);
		}
		itemSet.add( repoItem );
		
	}

	
	public TASVertex getVertex( String id ) {
		return verticesByVertexId.get( id );
	}
	
	public TASRepoItem getByVertexId( String id ) {
		return itemsByVertexId.get( id );
	}
	
	public Collection<TASRepoItem> getItemsByVertexType( String type ) {
		Set<TASRepoItem> items = itemsByVertexType.get( type );
		return items != null ? items : Collections.emptySet();
	}
	
	public Collection<TASRepoItem> getItemsByMdrType( String type ) {
		Set<TASRepoItem> items = itemsByMdrType.get( type );
		return items != null ? items : Collections.emptySet();
	}
	
	
}
 
