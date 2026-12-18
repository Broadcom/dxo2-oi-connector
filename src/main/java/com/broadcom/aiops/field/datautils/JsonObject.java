package com.broadcom.aiops.field.datautils;

import java.util.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.jayway.jsonpath.*;

public class JsonObject {

	static JsonNodeFactory nf = JsonNodeFactory.instance;
	static ObjectMapper mapper = new ObjectMapper();
	
	ObjectNode objNode;
	Object callbackObj;
	Map<String,String> metadata = new HashMap<String,String>();
	Map<String,ArrayNode> metadataArr = new HashMap<String,ArrayNode>();
	
	DocumentContext rawJsonData = null;
	
	public JsonObject() {
		objNode = nf.objectNode();
	}
	
	public JsonObject( ObjectNode node) {
		objNode = ( node != null ) ? node : nf.objectNode();
	}
	
	public JsonObject ( ObjectNode node, Object _callback ) {
		objNode = ( node != null ) ? node : nf.objectNode();
		callbackObj = _callback;
	}

	public String get( String propName ) {
		return get( propName, (String) null );
	}
	
	public String get( String propName, boolean isReq ) throws InvalidDataException {
		return get( propName, null, isReq );
	}
	
	public String get( String propName, String defval ) {
		String retval = null;
		try {
			retval = get( propName, defval, false );
		}
		catch ( InvalidDataException ex ) {}
		
		return retval;
	}
	
	public String get( String propName, String defval, boolean isReq ) throws InvalidDataException {
		String retval = defval;

		JsonNode node = getTextNodeFromPath( propName );
		
		if ( node != null )
			retval = node.asText();
		else
			if ( retval == null && isReq ) 
				throw new InvalidDataException( "Property '" + propName + "' not found" );
			
		return retval;
	}
	
	JsonNode getNode( String name ) {
		return objNode.get( name );
	}
	
	JsonNode getNodeFromPath( String path ) {
		JsonNode node = null;
		
		if ( path.startsWith( "$" ))
			path = path.substring(2);
		
		String[] pathEntries = path.split( "\\." );
		node = objNode;
		for ( String nodeName : pathEntries ) {
			if ( node != null )
				node = node.get( nodeName );	
			if ( node == null )
				break;
		}
		
		return node;
	}
	
	JsonNode getTextNodeFromPath( String path ) {
		JsonNode node = getNodeFromPath( path );
		
		if ( node instanceof ArrayNode || node instanceof ObjectNode)
			if ( node instanceof ArrayNode )
				node = node.get( 0 );
			else
				node = null;  // ObjectNode results not supportred
		
		return node;
	}
	
	public DocumentContext getRawJson() {
		return rawJsonData;
	}
	
	public void addHeader( String parmName, String value ) {
		metadata.put( parmName, value );
	}
	
	public String getHeader( String parmName ) {
		return metadata.get( parmName );
	}
	
	public void addHeaderArray( String parmName, ArrayNode arr ) {
		metadataArr.put( parmName, arr );
	}
	
	public ArrayNode getHeaderArray( String parmName ) {
		return metadataArr.get( parmName );
	}
	
	/*
	JsonNode getNodeTryUpper( String propName ) {
		JsonNode node = objNode.get( propName );
		if ( node == null && propName.length() > 0 ) {
			boolean tryAgain = true;
			char firstChar = propName.charAt(0);
			if ( Character.isLowerCase( firstChar ) )
				firstChar = Character.toUpperCase( firstChar );
			else if ( Character.isUpperCase( firstChar )) 
				firstChar = Character.toLowerCase( firstChar );
			else
				tryAgain = false;
			
			if ( tryAgain ) {
				String newName = Character.toString( firstChar );
				if ( propName.length() > 1 )
					newName = newName + propName.substring( 1 );
				node = objNode.get( newName );
			}
		}
		
		return node;
	}
	*/
	
	public Integer getAsInt( String propName ) {
		return getAsInt( propName, null );
	}
	
	public Integer getAsInt( String propName, Integer defval ) {
		Integer retval = null;
		JsonNode node = getTextNodeFromPath( propName );
		
		if ( node != null )
			retval = node.asInt();
		else 
			retval = defval;
		
		return retval;
	}
	
	public Double getAsDouble( String propName ) {
		return getAsDouble( propName, null );
	}
	
	public Double getAsDouble( String propName, Double defval ) {
		Double retval = null;
		JsonNode node = getTextNodeFromPath( propName );
		
		if ( node != null )
			retval = node.asDouble();
		else
			retval = defval;
		
		return retval;
	}

	public boolean getAsBool( String propName, boolean defval ) {
		boolean retval;
		JsonNode node = getTextNodeFromPath( propName );
		
		if ( node != null )
			retval = node.asBoolean();
		else
			retval = defval;
		
		return retval;
	}
	
	public ArrayNode getStrAsArray( String propName ) {
		ArrayNode retArr = null;

		String value = get( propName );
		
		if ( value != null ) {
			retArr = nf.arrayNode();
			retArr.add( value );
		}
		
		return retArr;
	}
	
	public ArrayNode getAsArray( String propName ) {
		ArrayNode retval = null;
		JsonNode node = getNodeFromPath ( propName );
		
		if ( node != null )
			retval = (ArrayNode) node;
		
		return retval;
	}
	
	public ObjectNode getParent( String fieldRef ) {
		JsonNode parent = null;
		
		String[] pathEntries = fieldRef.split( "\\." );
		
		JsonNode node = objNode;
		for ( String nodeName : pathEntries ) {
			parent = node;
			node = node.get( nodeName );
			if ( node == null )
				break;
		}
		
		if ( node != null )
			return (ObjectNode) parent;
		else
			return null;
	}
	
	public void updateField( String fieldRef, String newValue ) {
		ObjectNode parent = getParent( fieldRef );
		
		String[] pathEntries = fieldRef.split( "\\." );
		String fieldName = pathEntries[ pathEntries.length - 1 ];
		if ( parent != null )
			parent.put( fieldName, newValue );
		
		return;
	}
	
	public List<String> getAsList( String propName ) {
		ArrayNode node = ( ArrayNode ) objNode.get( propName );
		List<String> stringList = mapper.convertValue(node, List.class);
		
		return stringList;
	}
	
	public ObjectNode getNode() {
		return objNode;
	}

	public JsonObject setNode( ObjectNode node ) {
		objNode = node;
		
		return this;
	}
	
	public Object getCallbackObj() {
		return callbackObj;
	}
	
	public String toString() {
		return objNode.toPrettyString();
	}
	
	public String toStringRaw() {
		return objNode.toString();
	}
	
}
