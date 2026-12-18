package com.broadcom.aiops.field.oiconn.data;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

public class TASDocument {

	static final Logger logger = LogManager.getLogger( TASDocument.class );	
	static JsonNodeFactory nf = JsonNodeFactory.instance;

	ObjectNode docRoot;
	ArrayNode vertices, edges;
	
	public TASDocument() {
		init( 28 );  // Default 4weeks TTL
	}
	
	public TASDocument( int ttlDays ) {
		init( ttlDays);
	}
	
	public TASDocument( double ttlDays ) {
		init( ttlDays );
	}

	void init( double ttlDays ) {
		docRoot = nf.objectNode();

		setTtl( ttlDays );
		ObjectNode graph = nf.objectNode();
		docRoot.set( "graph", graph);
		vertices = nf.arrayNode();
		graph.set( "vertices",  vertices);
		edges = nf.arrayNode();
		graph.set( "edges", edges );		
	}
	
	
	public void setTtl( double ttlDays ) {
		long ttl;
		if ( ttlDays < 0 )
			ttl = 1;
		else
		    ttl = Math.round( ttlDays * 86400.0 ) * 1000;
		
		docRoot.put( "ttl", new Long( ttl ) );  // One month in ms
	}
	
		
	public void addVertex( TASVertex v ) {
		vertices.add( v.getJson() );
	}

	public void addRel( TASRelationship rel ) {
		if ( edges == null )
			logger.error( "Edges is null" );
		edges.add( rel.getJson() );
	}

	public void addRel( String source, String target ) {
		ObjectNode edge = nf.objectNode();
		
		edge.put( "rel_type", "AggregateOf" );
		edge.put( "from", source );
		edge.put( "to", target );
		
		edges.add( edge );
	}
	
	public ObjectNode getDoc() {
		return docRoot;
	}
	
	public int getVertexCnt() {
		return vertices.size();
	}
	
	public int getEdgeCnt() {
		return edges.size();
	}

}
