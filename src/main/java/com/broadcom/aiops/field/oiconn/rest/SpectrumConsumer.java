package com.broadcom.aiops.field.oiconn.rest;

import java.io.StringReader;
import java.util.*;
import java.util.concurrent.BlockingQueue;

import org.slf4j.*;
import org.jdom2.*;
import org.jdom2.output.*;
import org.jdom2.output.Format.TextMode;

import com.broadcom.aiops.field.utils.Utils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.data.PolledPayload;

public class SpectrumConsumer extends RESTConsumer {
	static Logger logger = LoggerFactory.getLogger(SpectrumConsumer.class);
	
	XMLOutputter xmlOutputter; 

	Document queryDocTempl;
	Element queryRoot, filteredModelsAnd;
	Namespace rs = Namespace.getNamespace( "http://www.ca.com/spectrum/restful/schema/request"  );
	Namespace filter = Namespace.getNamespace( "http://www.ca.com/spectrum/restful/schema/filter" );
	List<String> attrList;

	public SpectrumConsumer(ConsumerConfig _config, BlockingQueue<PolledPayload> outQ) {
		super(_config, outQ);
		logger.info( "Spectrum consumer" );
		// TODO Auto-generated constructor stub
	}
	
	@Override
	public boolean extraInit() {
		boolean retval = false;
		
		Format format = Format.getCompactFormat();
		format.setTextMode( TextMode.NORMALIZE );
		xmlOutputter = new XMLOutputter( format );
		
		queryDocTempl = ConfigUtils.loadAndParseXml( "SpectrumQueryBase.xml" );
		
		if ( queryDocTempl != null ) {
			attrList = dsConfig.getSettings().getAsList( "invattributes" );
			
			if ( attrList != null ) {
				Element root = queryDocTempl.getRootElement();
				for ( String attr : attrList ) {
					Element elem = new Element( "requested-attribute", rs );
					elem.setAttribute( "id", attr );
					root.addContent( elem );
				}

				logger.debug( "Query template: " + xmlOutputter.outputString( queryDocTempl ));
				
				mdrConn.setHeader( "Content-Type", "application/xml" );
				
				retval = true;
			}
			else 
				logger.error( "Missing 'invattributes'" );
		}

		return retval;
	}
	
	@Override 
	Element collectFromUrlXml( String urlTempl, JsonObject extraSettings, Object loopDataObj ) {
		String urlStr = expandUrl( urlTempl, extraSettings, loopDataObj );
		
		JsonObject loopData = (JsonObject) loopDataObj;
		String filterAttr = loopData.get( "attribute" );
		String oper = loopData.get( "oper" );
		String filterVal = loopData.get( "value" ); 
		
		logger.debug( "Filter criteria: " + loopData.toStringRaw() );
		
		Element operElem = new Element( oper, filter );
		Element attrElem = new Element( "attribute", filter );
		attrElem.setAttribute( "id", filterAttr );
		Element valueElem = new Element( "value", filter );
		valueElem.setText( filterVal );
		attrElem.addContent( valueElem );
		operElem.addContent( attrElem );
		
		Document queryDoc = queryDocTempl.clone();
		Element rootElem = queryDoc.getRootElement();
		logger.debug( "Root elem: " + rootElem.toString());
		//Element insertPoint = queryDoc.getRootElement().getChild( "target-models", rs ).getChild( "models-search", rs ).getChild( "search-criteria", rs ).getChild( "filtered-models" ).getChild( "and" );
		Element insertPoint = queryDoc.getRootElement().getChild( "target-models", rs ).getChild( "models-search", rs ).getChild( "search-criteria", rs ).getChild( "filtered-models", filter ).getChild( "and", filter );
		
		if ( insertPoint == null )
			logger.info( "Null value" );;
			
		insertPoint.addContent( operElem );  // operElem is the parent of the filter sub-tree
		
		logger.debug( "Querying for filter " + xmlOutputter.outputString( operElem ));

		logger.debug( "Calling Url " + urlStr );
		
		Element results = null;
		
		boolean success = mdrConn.callApiXml( urlStr, xmlOutputter.outputString( queryDoc ) );
		if ( success ) {
			try { 
				Document doc = builder.build( new StringReader( mdrConn.getResponse() ));
				results = doc.getRootElement();
				if ( logger.isTraceEnabled() )
					logger.trace( "Results: " + xmlOutputter.outputString( doc ));
			}
			catch ( Exception ex ) {
				logger.error( "Error parsing XML response " + ex.getMessage(), ex );
				logger.error( mdrConn.getResponse() );
			}
		}
		
		return results;
	}
	
	@Override
	ArrayNode getResultArrXml( Element results, String resultsAttr, String entryTag ) {
		ArrayNode resultArr = nf.arrayNode();

		List<Element> xmlResultArr = new ArrayList<Element>();
		
		if ( results != null ) { 
			Element arrayElem = null;
			for ( Element child : results.getChildren() )
				if ( child.getName().equals( resultsAttr ) ) {
					arrayElem = child;
					break;
				}
			
			if ( arrayElem != null ) 
				xmlResultArr = arrayElem.getChildren();
			else
				logger.error( "Arrey tag '" + resultsAttr + "' not found" );
		}
		
		if ( xmlResultArr.size() == 0 )
			logger.warn( "getResultArrXml: empty result set" + ( entryTag != null ? " - no '" + entryTag + "' entries found" : "" ));

		resultArr = convertXmlArrToJson( xmlResultArr, entryTag );
		
		logger.trace( "Raw results converted to JSON: " + resultArr.toString() );
		
		logger.debug( resultArr.size() + " results returned" );
		
		return resultArr;
	}
	
	ArrayNode convertXmlArrToJson( List<Element> xmlResultArr, String entryTag ) {
		
		ArrayNode resultArr = nf.arrayNode();
		
		for ( Element elem : xmlResultArr ) {
			if ( entryTag == null || elem.getName().equals( entryTag )) {
				ObjectNode node = nf.objectNode();
				node.put( "ModelHandle", elem.getAttributeValue( "mh" ) );
				node.put( "oilayer", "NETWORK_SPECTRUM" );
				
				List<Element> respAttrs = elem.getChildren();
				for ( Element attr : respAttrs )
					if ( attr.getName().equals( "attribute" ))
						node.put( attr.getAttributeValue( "id" ), attr.getText() );
				
				resultArr.add( node );
			}
		}
		
		return resultArr;
	}
}
 
