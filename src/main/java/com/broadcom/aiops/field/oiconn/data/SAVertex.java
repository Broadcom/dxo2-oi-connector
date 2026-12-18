package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.databind.*;


public class SAVertex extends Vertex {

	static final Logger logger = LogManager.getLogger( SAVertex.class );

	String svcName, rootSvcName;
	ObjectNode attrsObj = nf.objectNode();
	ArrayNode svcContArr = nf.arrayNode();
	ArrayNode rootSvcArr = nf.arrayNode();
	ArrayNode tagsArr = nf.arrayNode();
	ArrayNode traverseArr = nf.arrayNode();
	
	boolean hasData;
	
	public SAVertex( String _name, String _rootSvc, boolean _hasData, boolean _edgeMode ) {
		svcName = _name;
		rootSvcName = _rootSvc;
		hasData = _hasData;
		
		attrs.put( "name",  svcName);
		attrs.put( "state", "ACTIVE" );
		if ( hasData ) {
			defTraverseQuery();
			addSvcQuery();
		}
		rootSvcArr.add( rootSvcName );
	
		/*
		if ( _edgeMode )
			tagsArr.add( "QUERY_EDGE" );
		*/
	}
	
	public ObjectNode getJson() {
		ObjectNode vertex = nf.objectNode();
				
		for ( String attr : attrs.keySet() )
			attrsObj.put( attr, attrs.get( attr ) );
		
		attrsObj.set( "serviceContent", svcContArr);
		//attrsObj.set( "root_service", rootSvcArr);
		attrsObj.set( "tags", tagsArr);
		attrsObj.set( "metrics", nf.arrayNode() );
		
		for ( String nodeName : objAttrs.keySet() ) 
			attrsObj.set( nodeName, objAttrs.get( nodeName ));
		
		vertex.set( "attributes", attrsObj );
		
		return vertex;
	}

	void addSvcQuery() {
		ArrayNode qryObjArr = nf.arrayNode();
		ObjectNode qryObj = nf.objectNode();
		
		qryObj.put( "attributeName", "service_member" );
		qryObj.put( "attributeValue", svcName );
		
		qryObjArr.add( qryObj );
		
		ObjectNode obj = nf.objectNode();
		obj.set( "query", qryObjArr );
		obj.set( "traverseQueries", traverseArr );
		
		svcContArr.add( obj );
	}
	
	void defTraverseQuery() {
		ObjectNode objNode = getTraverseObj( "FORWARD", "contains", "Service contains", 1 );
		nestTraverse( objNode, getTraverseObj( "ANY", "isadjacentto", "Neighbors", 1 ));
		nestTraverse( objNode, getTraverseObj( "BACKWARD", "isHostFor", "System to Host", 1 ));
		nestTraverse( objNode, getTraverseObj( "FORWARD", "isHostFor", "Host to System", 1));
		nestTraverse( objNode, getTraverseObj( "BACKWARD", "contains", "Host to App", 1 ));
		
		traverseArr.add( objNode );
	}
	
	ObjectNode getTraverseObj( String dir, String semantic, String label, int repeat ) {
		ObjectNode obj = nf.objectNode();
		
		obj.put( "direction", dir );
		obj.put( "semantic", semantic );
		obj.put( "displayName", label );
		obj.put( "repeat", repeat );
		obj.put( "keepLevelContent", true );
		obj.put( "keepBaseContent",  true );
		obj.set( "next", nf.arrayNode() );
		
		return obj;
	}
	
	ObjectNode nestTraverse( ObjectNode parent, ObjectNode nestObj ) {
		ArrayNode nextArr = (ArrayNode) parent.get( "next" );
		nextArr.add( nestObj) ;
		
		return nestObj;
	}
}
