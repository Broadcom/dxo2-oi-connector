package com.broadcom.aiops.field.oiconn.connect;
import java.io.IOException;

import com.fasterxml.jackson.databind.node.*;

import org.apache.logging.log4j.*;

public class TASAttrLayerQuery extends TASAttrQuery {
	
	static final Logger logger = LogManager.getLogger( TASAttrLayerQuery.class );
	
	String layer;

	public TASAttrLayerQuery(TASConnection _conn, String[] _attrList, String _layer) {
		super(_conn, _attrList);
		
		layer = _layer;
	}

	@Override
	public void genQueryBody() throws IOException {
		ObjectNode attrInObj = nf.objectNode();
		ObjectNode layerInObj = nf.objectNode();
		
		layerInObj.put( "op", "LAYER" );
		layerInObj.put( "value", layer );

		attrInObj.put( "op", "ATTRIBUTE" );
		attrInObj.set( "expressions", exprArr );
		attrInObj.set( "input", layerInObj );
		
		filterObj.put( "op", "TAKE_VERTICES" );
		filterObj.set( "input", attrInObj );
		
		queryBody = mapper.writer().withDefaultPrettyPrinter().writeValueAsString( queryObj );
		logger.debug( "attr queryBody = " + queryBody);

	}

}
