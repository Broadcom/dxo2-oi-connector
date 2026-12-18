package com.broadcom.aiops.dxoi.jsondoc;

import org.apache.log4j.Logger;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.core.*;

public class JarvisDocument {

	static final Logger logger = Logger.getLogger( JarvisDocument.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	
	String indexName, tenantId, docType, docVer;
	ObjectNode docRoot, header, thisDoc, bodyDoc;
	ArrayNode documents, body;
	
	
	public JarvisDocument( String _tenant, String _doc_type, String _doc_ver ) {
		tenantId = _tenant;
		docType = _doc_type;
		docVer = _doc_ver;
		
		docRoot = nf.objectNode();
		documents = nf.arrayNode();
		header = nf.objectNode();
		body = nf.arrayNode();
		bodyDoc = nf.objectNode();
		//body.add( bodyDoc );
		
		header.put( "product_id", "ao" );
		header.put( "tenant_id", _tenant );
		header.put( "doc_type_id", _doc_type );
		header.put( "doc_type_version", _doc_ver );
		
		thisDoc = nf.objectNode();
		thisDoc.set( "header", header );
		thisDoc.set( "body", body );
		
		documents.add( thisDoc );
		
		docRoot.set( "documents", documents);
	}
	
	public void setBody( ArrayNode _body ) {
		bodyDoc = (ObjectNode) _body.get(0);
		thisDoc.set( "body", _body );
	}
	
	public void setBody( ObjectNode _body ) {
		bodyDoc = _body;
	}
	
	public ObjectNode getBodyObj() {
		return bodyDoc;
	}
	
	public void addDoc( ObjectNode _doc ) {
		body.add( _doc );
	}
	
	public void addToHeader( String field, String value ) {
		header.put( field, value );
	}
	
	public void addToBody( String field, String value ) {
		bodyDoc.put( field, value );
	}
	
	public ObjectNode getDocument() {
		return docRoot;
	}
	
}
