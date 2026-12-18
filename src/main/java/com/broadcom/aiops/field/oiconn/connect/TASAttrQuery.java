package com.broadcom.aiops.field.oiconn.connect;

import java.util.*;
import java.io.IOException;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.node.*;

public class TASAttrQuery extends TASQuery {

	static final Logger logger = LogManager.getLogger( TASAttrQuery.class );

	ArrayNode exprArr;
	List<String> layers = new ArrayList<String>();
	
	public TASAttrQuery(TASConnection _conn, String[] _attrList) {
		super(_conn, _attrList);
		
		exprArr = nf.arrayNode();
	}

	public TASAttrQuery( TASConnection _conn, String[] _attrList, ArrayNode _exprArr ) {
		this( _conn, _attrList );
		
		exprArr = _exprArr;
	}
	
	@Override
	public void genQueryBody() throws IOException {
		ObjectNode inputObj = nf.objectNode();
		
		ArrayNode layerArr = getLayers();
		
		inputObj.put( "op", "LAYER" );
		inputObj.set( "values", layerArr );
		
		filterObj.put( "op", "ATTRIBUTE" );
		filterObj.set( "input", inputObj);
		filterObj.set( "expressions", exprArr );
		
		queryBody = mapper.writer().withDefaultPrettyPrinter().writeValueAsString( queryObj );
		logger.trace( "attr queryBody = " + queryBody);
	}
	
	ArrayNode getLayers() {
		ArrayNode layerArr = nf.arrayNode();
		
		if ( layers.size() == 0 )
			layerArr.add( "CUSTOM" );
		else
			for ( String layer : layers )
				layerArr.add( layer );
		
		return layerArr;
	}
	
	public void addAttrExpr( String attr, String valExpr, boolean isRegex ) {
		ObjectNode expr = nf.objectNode();
		
		expr.put( "name",  attr );
		ArrayNode valArr = nf.arrayNode();
		valArr.add( valExpr );
		expr.set( "values",  valArr );
		expr.put( "operator", ( isRegex ? "MATCHES" : "IN" ));
		
		exprArr.add( expr );
	}
	
	public void addLayer( String layer ) {
		layers.add( layer );
	}
}
