package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import org.slf4j.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.utils.*;

public class TASVertex {

	static JsonNodeFactory nf = JsonNodeFactory.instance;
	
	protected String uniqueId, name, type, layer;
	protected String externalId;
	protected boolean productInKey;
	protected ObjectNode vertexObj, attrObj;
	protected WritableJsonObject attrs;
	
	public TASVertex() {
		attrObj = nf.objectNode();
		attrs = new WritableJsonObject( attrObj );
	}
	
	public TASVertex(String _id, String _name, String _type) {
		name = _name;
		type = _type;
		if ( _id != null )
			externalId = _id;
		
		attrObj = nf.objectNode();
		attrs = new WritableJsonObject( attrObj );

		if ( _name != null )
			attrs.addAttr( "name", _name );
		if ( _type != null )
			attrs.addAttr( "type",  _type );
	}
	
	public TASVertex( JsonObject obj ) throws InvalidDataException {
		this( obj, null );
	}
	
	public TASVertex( WritableJsonObject obj ) throws InvalidDataException {
		this( obj, true, null );
	}
	
	// This constructor uses the obj parameter AS the attribute object for the vertex
	public TASVertex( WritableJsonObject obj, boolean prodInKey, String _layer ) throws InvalidDataException {
		attrs = obj;
		attrObj = obj.getNode();
		productInKey = prodInKey;
		layer = _layer;
		
		vertexObj = nf.objectNode();

		name = obj.get( "name", true );
		type = obj.get( "type", true );
		String ciUniqueId = obj.get( "ci_unique_id" );
		String product = obj.get( "product", true );
		externalId = genKey( product, ciUniqueId );

		vertexObj.put( "externalId", externalId );
		vertexObj.set( "attributes", attrObj );

	}
	
	// This constructor creates a new WritableJsonObject and copies some data from the source object
    // It is meant for a situation where the obj paramater is a polled object with data we don't want
	public TASVertex( JsonObject obj, String attrList ) throws InvalidDataException {
		this( new WritableJsonObject( nf.objectNode() ));
		
		attrs.copyAttrs( obj.getNode(), attrList );
	}
	
	public String genKey( String product, String ciUniqueId ) {
		if ( layer == null ) 
			layer = "CUSTOM";
		
		if ( productInKey )
			return layer + ":" + product + ":" + ciUniqueId;
		else {
			return layer + ":" + ciUniqueId;
		}
	}

	public ObjectNode getJson() {
		if ( vertexObj == null ) {
			vertexObj = nf.objectNode();
			if ( externalId == null ) {
				String ciUniqueId = attrs.get( "ci_unique_id" );
				String product = attrs.get( "product" );
				externalId = genKey( product, ciUniqueId );
			}

			vertexObj.put( "externalId", externalId );
			vertexObj.set( "attributes", attrObj );
		}
		
		return vertexObj; 
	}
	
	public void addAttr( String key, String value ) {
		attrObj.put( key,  value );
	}
	
	public void addAttr( String key, JsonNode value ) {
		attrObj.set( key, value );
	}
	
	public String getAttr( String key ) {
		return attrs.get( key );
	}
	
	public String getName() {
		return name;
	}
	
	/*
	public Set<Map.Entry<String,String>> getAttrs() {
		return attrs.entrySet();
	}
	*/
	
	public String getId() {
		return externalId;
	}
	
	public String setId( String _id ) {
		externalId = _id;
		return externalId;
	}
	
	public ObjectNode getAttrsObj() {
		return attrs.getNode();
	}
	
	public String toString() {
		String retval = "{ id = " + externalId + ", name = " + name + ", type = " + type + " }";
		
		return retval;
	}
}
