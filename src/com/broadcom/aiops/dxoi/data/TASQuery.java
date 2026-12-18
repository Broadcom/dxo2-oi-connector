package com.broadcom.aiops.dxoi.data;
import java.io.*;
import java.util.*;

import org.apache.log4j.Logger;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.core.*;

import com.broadcom.aiops.dxoi.connect.*;

public abstract class TASQuery {
	
	TASConnection conn;
	ObjectMapper mapper = new ObjectMapper();
	String queryBody;
	ObjectNode queryObj;
	ObjectNode filterObj;
	String[] selectAttrList;
	
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	static final Logger logger = Logger.getLogger( TASQuery.class );
	
	public TASQuery( TASConnection _conn, String[] _attrList ) {
		conn = _conn;
		selectAttrList = _attrList;
		
		genQueryObjShell();
	}
	
	public JsonNode execute() {
		return conn.executeQuery( this );
	}
	
	public abstract void genQueryBody() throws IOException;
	
	public String getQueryBody() throws IOException {
		if ( queryBody == null ) 
			genQueryBody();
		
		return queryBody;
	}
	
	public void genQueryObjShell() {
		queryObj = nf.objectNode();
		filterObj = nf.objectNode();
		queryObj.set( "filter", filterObj );
		
		if ( selectAttrList != null && selectAttrList.length > 0) {
			ArrayNode attrs = nf.arrayNode();
			for ( String attr : selectAttrList ) 
				attrs.add( attr );
			ObjectNode attrNode = nf.objectNode();
			attrNode.set( "attributes", attrs );
			queryObj.set( "projectionFilter", attrNode );
		}
	}
}
