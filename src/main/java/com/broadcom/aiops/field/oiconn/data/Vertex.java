package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.core.*;

import com.jayway.jsonpath.*;

public class Vertex {
	static final Logger logger = LogManager.getLogger( Vertex.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	
	protected String uniqueId, name, type;
	protected Map<String,String> attrs = new HashMap<String,String>();
	protected Map<String,JsonNode> objAttrs = new HashMap<String, JsonNode>();
	
	public Vertex() {
	}

	public Vertex( String _id, String _name, String _type ) {
		uniqueId = _id;
		name = _name;
		type = _type;		
	}
	
	public void addAttr( String key, String value ) {
		attrs.put( key,  value );
	}
	
	public void addAttr( String key, JsonNode value ) {
		objAttrs.put( key, value );
	}
	
	public String getAttr( String key ) {
		return attrs.get( key );
	}
	
	public String getName() {
		return name;
	}
	
	public Set<Map.Entry<String,String>> getAttrs() {
		return attrs.entrySet();
	}
	
	public String getId() {
		return uniqueId;
	}
	
	public String setId( String _id ) {
		uniqueId = _id;
		return uniqueId;
	}
	
	public ObjectNode getJson() {
		ObjectNode vertex = nf.objectNode();
		
		vertex.put( "name",  name );
		vertex.put( "source_id", uniqueId);
		vertex.put( "ci_id", uniqueId );
		vertex.put( "type", type );
		
		return vertex;
	}
	
	public String toString() {
		String retval = "{ id = " + uniqueId + ", name = " + name + ", type = " + type + " }";
		
		return retval;
	}
}
