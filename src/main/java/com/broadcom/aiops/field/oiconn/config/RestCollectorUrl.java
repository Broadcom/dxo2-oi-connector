package com.broadcom.aiops.field.oiconn.config;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

public class RestCollectorUrl {

	public static Logger logger = LoggerFactory.getLogger( RestCollectorUrl.class );
	
	String id, url;
	ObjectNode nextPageObj;
	
	public RestCollectorUrl() {
	}
	
	public void setId( String _id ) {
		id = _id;
	}
	
	public String getId() {
		return id;
	}
	
	public void setUrl( String _url ) {
		url = _url;
	}
	
	public String getUrl() {
		return url;
	}
	
	public void setNextPage( ObjectNode node ) {
		nextPageObj = node;
	}
	
	public ObjectNode getNextPage() {
		return nextPageObj;
	}
	
	public String getNextPageUrl() {
		if ( nextPageObj != null && nextPageObj.get ( "url" ) != null )
			return nextPageObj.get( "url" ).asText();
		else
			return null;
	}
	
	public String getNextPageSetting( String attr ) {
		if ( nextPageObj.get( attr ) == null )
			return null;
		else
			return nextPageObj.get( attr ).asText();
	}
}
