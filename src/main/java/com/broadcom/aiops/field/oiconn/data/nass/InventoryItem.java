package com.broadcom.aiops.field.oiconn.data.nass;

import java.util.*;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.broadcom.aiops.field.oiconn.connect.*;
import com.broadcom.aiops.field.oiconn.data.TASDocument;
import com.broadcom.aiops.field.oiconn.data.TASVertex;
import com.broadcom.aiops.field.utils.*;

public class InventoryItem {

	static final Logger logger = LogManager.getLogger( InventoryItem.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;		
	
	TASVertex vertex;
	Map<String,String> rawMap;
	Map<String,Metric> metrics = new HashMap<String,Metric>();
	
	public InventoryItem( TASVertex _vertex ) {
		this( _vertex, new HashMap<String,String>() );
	}
	
	public InventoryItem( TASVertex _vertex, Map<String,String> invData ) {
		this( _vertex, invData, true );
	}
	
	public InventoryItem( TASVertex _vertex, Map<String,String> invData, boolean doPost ) {
		vertex = _vertex;
		rawMap = invData;
		
		if ( doPost )
			postVertex();
	}
	
	public void addMetric( Metric met ) {
		logger.debug( vertex.getName() + " - Adding metric " + met.getMetricName() + " (" + met.metricID + ")" );
		metrics.put( met.getMetricName(), met );
	}
	
	public Metric getMetric( String resource ) {
		return metrics.get( resource );
	}
	
	public String getAttrValue( String attrName ) {
		String retval = vertex.getAttr( attrName );
		if ( retval == null )
			retval = rawMap.get( attrName );
		
		return retval;
	}
	
	public String getAttrValue( String attrName, String defVal ) {
		String retval = getAttrValue( attrName );
		if ( retval == null )
			retval = defVal;
		
		return retval;
	}
	
	public String getId() {
		return vertex.getId();
	}
	
	public String getName() {
		return vertex.getName();
	}
	
	public void postVertex() {
		TASConnection tasconn = OIUtils.getTASConn();
		
		TASDocument doc = new TASDocument();
		doc.addVertex( vertex );

		logger.debug( "Publishing vertex " + doc.getDoc().toString() );
		if ( OIUtils.isPostOK() ) {
			boolean success = tasconn.callAPI( "/tas/graph/store", doc.getDoc().toString(), false );
			if ( !success )
				logger.error( "TAS vertex store failed, status = " + tasconn.getRespStatus() );			
		}
		else
			logger.warn( "postok = false. Nothing published" );
	}
}
