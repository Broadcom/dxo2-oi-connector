package com.broadcom.aiops.field.datautils;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import org.slf4j.*;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.JsonNode;


public class WritableJsonObject extends JsonObject {
	public static Logger logger = LoggerFactory.getLogger(WritableJsonObject.class);
	
	public WritableJsonObject() {
		super();
	}
	
	public WritableJsonObject( ObjectNode node ) {
		super( node );
	}
	
	public WritableJsonObject ( ObjectNode node, Object callback ) {
		super( node, callback );
	}

	public void addAttr( String propName, JsonNode node ) {
		objNode.set( propName, node );
	}
	
	public void addAttr( String propName, String str ) {
		objNode.put( propName, str );
	}
	
	public void addAttr( String propName, Integer intval ) {
		objNode.put( propName, intval );
	}
	
	public void addAttr( String propName, Double doubleval ) {
		objNode.put( propName, doubleval );
	}
		
	public void addIfNotNull( String propName, String str ) {
		if ( str != null && !str.equals( "null") && !str.isEmpty() )
			objNode.put( propName, str );
	}
	
	public void addIfNotNull( String propName, Integer intval ) {
		if ( intval != null )
			objNode.put( propName, intval );
	}
	
	public void addIfNotNull( String propName, Double doubleval ) {
		if ( doubleval != null )
			objNode.put( propName, doubleval );
	}
	
	public void copyAttrs( ObjectNode srcNode, String attrList ) {
		List<String> attrs = null;
		
		if ( attrList != null )
			attrs = Arrays.asList( attrList.split( "," ) );
		
		copyAttrs( srcNode, attrs );
	}
	
	public void copyAttrs( ObjectNode srcNode, List<String> attrList ) {
		if ( srcNode == null || srcNode.size() == 0 )
			return;

		if ( attrList == null || attrList.size() == 0 ) { 
			// Copy all attributes 
			Iterator<String> iter = srcNode.fieldNames();
			while ( iter.hasNext() ) {
				String attr = iter.next();
				addAttr( attr, srcNode.get( attr ) );
			}
		}
		else if ( attrList.size() == 1 && attrList.get(0).equals( "<<NONE>>" )) 
			return;
		else    // Copy only attributes in attrList	
			for ( String attr : attrList )
				addAttr( attr, srcNode.get( attr ));
	}
}
 
