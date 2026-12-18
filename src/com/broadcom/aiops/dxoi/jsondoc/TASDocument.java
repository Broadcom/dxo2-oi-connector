package com.broadcom.aiops.dxoi.jsondoc;

import org.apache.log4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

public class TASDocument {

	static final Logger logger = LogManager.getLogger( TASDocument.class );	
	static JsonNodeFactory nf = JsonNodeFactory.instance;

	ObjectNode docRoot;
	ArrayNode vertices, edges;
	
	public TASDocument() {
		init( 21 );  // Default 3 weeks TTL
	}
	
	public TASDocument( int ttlDays ) {
		init( ttlDays);
	}
	
	public TASDocument( double ttlDays ) {
		init( ttlDays );
	}

	void init( double ttlDays ) {
		docRoot = nf.objectNode();
		
		long ttl;
		if ( ttlDays < 0 )
			ttl = 1;
		else
		    ttl = Math.round( ttlDays * 86400.0f ) * 1000;
		
		logger.trace( "Creating TAS service shell" );

		docRoot.put( "ttl", new Long( ttl ) );  // One month in ms
		ObjectNode graph = nf.objectNode();
		docRoot.set( "graph", graph);
		vertices = nf.arrayNode();
		graph.set( "vertices",  vertices);
		edges = nf.arrayNode();
		graph.set( "edges", edges );		
	}
		
	public void addVertex( ObjectNode v ) {
		vertices.add( v );
	}

	public void addRel( ObjectNode rel ) {
		if ( edges == null )
			logger.error( "Edges is null" );
		edges.add( rel );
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
