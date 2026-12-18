package com.broadcom.aiops.dxoi.data;

import java.util.List;
import java.io.IOException;

import org.apache.log4j.Logger;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.dxoi.connect.*;

public class TASLayerQuery extends TASQuery {

	static final Logger logger = Logger.getLogger( TASLayerQuery.class );
	
	String layer;

	public TASLayerQuery( TASConnection _conn, String[] _attrList, String _layer ) {
		super( _conn, _attrList );
		
		layer = _layer;
	}
	
	@Override
	public void genQueryBody() throws IOException {
		ObjectNode inputObj = nf.objectNode();
		
		inputObj.put( "op", "LAYER" );
		inputObj.put( "value", layer );
		
		filterObj.put( "op", "TAKE_VERTICES" );
		filterObj.set( "input", inputObj);
		
		queryBody = mapper.writer().withDefaultPrettyPrinter().writeValueAsString( queryObj );
		logger.debug( "attr queryBody = " + queryBody);
	}

}
