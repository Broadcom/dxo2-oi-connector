package com.broadcom.aiops.field.oiconn.data;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.node.*;

public class Relationship {
	static final Logger logger = LogManager.getLogger( Relationship.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	
	String source, target;
	
	public Relationship() {
	}
	
	public Relationship( Vertex _src, Vertex _target ) {
		source = _src.getId();
		target = _target.getId();
	}
	
	public Relationship( String _src, String _target ) {
		source = _src;
		target = _target;
	}
	
	public ObjectNode getJson() {
		ObjectNode rel = nf.objectNode();
		
		rel.put( "from", source );
		rel.put( "to", target );
		rel.put( "rel_type", "AggregateOf" );
		
		return rel;
	}
	
	public String getSource() {
		return source;
	}
	
	public String getTarget() {
		return target;
	}
	
}
