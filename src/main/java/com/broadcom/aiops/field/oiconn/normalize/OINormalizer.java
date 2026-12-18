package com.broadcom.aiops.field.oiconn.normalize;

import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

import org.slf4j.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.oiconn.*;
import com.broadcom.aiops.field.oiconn.data.*;
import com.broadcom.aiops.field.datautils.*;


public class OINormalizer implements Runnable {
	static Logger logger = LoggerFactory.getLogger(OINormalizer.class);

	static Pattern formatPattern = Pattern.compile( "\\$\\{([ \\w\\$\\(\\)\\.\\-]+?)\\}" );
	
	BlockingQueue<PolledPayload> normQ;
	BlockingQueue<TASQPayload> ingestQ;
	JsonNodeFactory nf = JsonNodeFactory.instance;
	
	public OINormalizer( BlockingQueue<PolledPayload> inQ, BlockingQueue<TASQPayload> outQ ) {
		normQ = inQ;
        ingestQ = outQ;
	}
	
	public void run() {
		logger.info( "Starting OINormalizer" );
		
		boolean isRunning = true;
		
		int waitCnt = 0;
		PolledPayload payload = null;
		while ( isRunning || !normQ.isEmpty() ) {
			try {
				logger.trace( "Getting a payload from the normalization queue - size = " + normQ.size() );
				payload = normQ.poll( 60, TimeUnit.SECONDS );
			}
			catch ( InterruptedException ex ) {
				Thread.currentThread().interrupt();
				logger.info( "Thread interrupted - stopping" );
				isRunning = false;
			}	
			
			if ( payload == null ) { 
				if ( ++waitCnt == 10 ) {
					logger.info( "Waiting for data" );
					waitCnt = 0;
				}
				else
					logger.debug( "Waiting for data" );
			}
			else {
				WritableJsonObject newPayload = null;
				try {
					newPayload = process( payload );
				}
				catch ( Exception ex ) {
					logger.error( "Unchecked exception performing normalization of " + payload.getItem().getName() + " - " + ex.getMessage(), ex );
				}
				if ( newPayload == null ) // Something failed, required attributes missing, etc; 
					continue;
				try {
					if ( payload.getCategory() == DataCategory.INVENTORY || payload.getCategory() == DataCategory.TOPOLOGY ) {
						TASQPayload ingestPayload = new TASQPayload( payload.getProduct(), ( PolledInvItem ) payload.getItem(), newPayload, payload.getTASRepo() ); 
						while ( !ingestQ.offer( ingestPayload, 10, TimeUnit.SECONDS ) ) {
							logger.warn( "Waiting for ingestion queue" );
						}
						logger.trace( "Added Payload to TAS ingestion queue - size = " + ingestQ.size() );
					}
				}
				catch ( InterruptedException ex ) {
					Thread.currentThread().interrupt();
					logger.info( "Thread interrupted - will process remaining items in queue and then exit" );
					isRunning = false;
				}	
			}
		}
	}
	
	private WritableJsonObject process( PolledPayload payload ) {
		IMdrData item = payload.getItem();
		NormalizeConfig config = payload.getNormalization();
		JsonObject srcPayload = item.getPayload();

		String mdrType = item.getMdrType();
		MdrInvType typeObj = MdrInvType.get( mdrType, payload.getProduct() );
		boolean productInTasKey = true;
		if ( typeObj != null )
			productInTasKey = typeObj.getProductInVertexKey();
		logger.trace( "ProductInVertexKey: " + productInTasKey );
		
		List<NormalizationRule> normRules = config.getRules();
		
		logger.debug( "Processing normalization for " + mdrType + ": " + item.getName() );
		
		// Put data in new object;
		WritableJsonObject newPayload = null;

		// Basic payload initialization
		newPayload = new WritableJsonObject( nf.objectNode() );
		if ( payload.getCategory() == DataCategory.INVENTORY ) {
			newPayload.addAttr( "product", payload.getProduct() );
			newPayload.addAttr( "mdrtype", mdrType );
			
			// Auto-copy oitype if present
			if ( item.getOIType() != null )
				newPayload.addAttr( "oitype", item.getOIType());
			
			// Auto-copy oilayer if present
			if ( srcPayload.get( "oilayer" ) != null )
				newPayload.addAttr( "oilayer", srcPayload.get( "oilayer" ) );
			
			// Add any attributes added to the payload during the query process
			Map<String,String> addAttrs = item.getAddAttrs();
			for ( String key : addAttrs.keySet() )
				newPayload.addAttr( key, addAttrs.get( key ));
		}
		
		// Apply Global transforms if they exist
		NormalizationRule globalRule = config.getGlobalMappings();
		Set<String> missingFields = new HashSet<String>();
		Set<String> reqFields = new HashSet<String>();
		boolean isValid = true;
		
		try {
			if ( globalRule != null )
				applyTransforms( srcPayload, newPayload, globalRule, reqFields );
			
			//NormalizationRule rule = checkRuleMatch( item, normRules );
			// Loop through all rules and apply transforms for matching rules
			for ( NormalizationRule rule : normRules ) {
				if ( ruleMatches( item, rule ) )    // Item matched
					applyTransforms( srcPayload, newPayload, rule, reqFields );
			}
						
			// Ensure we have basics - name & type
			if ( newPayload.get( "name" ) == null )
				newPayload.addAttr( "name", item.getName() );
			
			// Translate oitype to type
			// Use mdrType for oitype if not set by rule
			if ( newPayload.get( "oitype" ) == null )
				newPayload.addAttr( "type", mdrType );
			else {
				newPayload.addAttr( "type", newPayload.get( "oitype" ));
				newPayload.getNode().remove( "oitype" );
			}
			
			// Set ci_unique_id if not set by rule
			if ( newPayload.get( "ci_unique_id" ) == null )
				newPayload.addAttr( "ci_unique_id", newPayload.get( "type" ) + ":" + item.getKey() );
			// Set a special attribute (to be deleted by ingestor if we need to add product to TAS vertex
			if ( productInTasKey ) 
				newPayload.addAttr( "tasproduct", payload.getProduct() );

			// Check for required attributes missing
			if ( reqFields.size() > 0 ) {
				logger.trace( "Checking required attributes: " );
				for ( String attr : reqFields ) {
					if ( newPayload.get( attr ) == null ) {
						isValid = false;
						missingFields.add( attr );
					}
				}
			}

			if ( logger.isTraceEnabled() )
				logger.trace( "Normalized payload: " + newPayload.toString() );
			
			if ( !isValid ) {
				logger.warn( "Required attributes '" + String.join( ",", missingFields ) + "' missing from normalized payload" );
				newPayload = null;
			}
		}
		catch ( Exception ex ) {
			logger.error( "Error applying normalization transforms for " + item.getName(), ex );
			newPayload = null;
		}
		
		return newPayload;
	}
	
	private void applyTransforms( JsonObject srcPayload, WritableJsonObject newPayload, NormalizationRule rule, Set<String> reqFields ) {
		logger.debug( "Applying transforms for rule " + rule.getRuleName() );
		
		applyCopyList( srcPayload, newPayload, rule.getCopylist() );
		applySetAttrs( srcPayload, newPayload, rule.getSetAttrProps() );
		applyValueMaps( srcPayload, newPayload, rule.getValuemaps() );
		applyMapAttrs( srcPayload, newPayload, rule.getMapAttrRules() );
		applyFormatRules( srcPayload, newPayload, rule.getFormatProps() );
		
		// Check for required attributes missing
		ArrayNode reqAttrArr = rule.getReqattrs();
		if ( reqAttrArr != null && reqAttrArr.size() > 0 ) {
			logger.trace( "Adding required attributes: " );
			for ( JsonNode attrNode : rule.getReqattrs() )
				reqFields.add( attrNode.asText() );
		}
	}

	//JJM 2025-01-20 - Logic changed to allow multiple matches - controlled above - this is probably obsolete - commenting out for now
	/*
	private NormalizationRule checkRuleMatch( IMdrData item, List<NormalizationRule> rules ) {
		NormalizationRule retval = null;
		
		try {
			for ( NormalizationRule rule : rules ) {
				logger.trace( "Checking rule " + rule.getRuleName() );
				
				List<RuleMatchCriteria> criteriaList = rule.getMatchCriteriaAsList();
				
				boolean isMatched = ruleMatches( item, rule );
				
				if ( isMatched ) {
					retval = rule;
					logger.trace( "Rule " + rule.getRuleName() + " matched" );
					break;
				}
			}
			
			if ( retval == null )
				logger.trace( "No rule matches" );
		}
		catch ( Exception ex ) {
			logger.warn( "Caught Exception checking ruies - skipping processing of " + item.getName(), ex );
		}
	
		return retval;
	}
	*/

	boolean ruleMatches( IMdrData item, NormalizationRule rule ) {
		boolean isMatched = false;
		for ( RuleMatchCriteria condition : rule.getMatchCriteriaAsList() ) {
			isMatched = checkCriteria( item, condition );
			if ( !isMatched )
				break;
		}

		return isMatched;
	}
	
	private boolean checkCriteria( IMdrData item, RuleMatchCriteria condition ) {
		String matchAttr = condition.getMatchAttr();
		
		String attrVal;
		if ( matchAttr.equals( "mdrtype" ) )		// Special case
			attrVal = item.getMdrType();
		else {
			attrVal = item.getPayload().get( matchAttr );
		}
		
		if ( attrVal == null )  // Not found
			return false;

		boolean retval = condition.checkMatch( attrVal );
				
		return retval;
	}

	private void applyCopyList( JsonObject srcObj, WritableJsonObject newPayload, String copyListStr ) {
		if ( copyListStr == null )
			return;
		
		logger.trace( "Applying copy list" );
		
		String[] copyList = copyListStr.split( "," );
		
		for ( String attrName : copyList ) {
			String attrVal = srcObj.get( attrName );
			if ( attrVal != null )
				newPayload.addAttr( attrName, attrVal );
		}
		
		logger.trace( "New payload: " + newPayload.toStringRaw() );
	}
	
	private void applySetAttrs( JsonObject srcObj, WritableJsonObject newPayload, Properties setRules ) {
		if ( setRules == null )
			return;
		
		logger.trace( "Applying set attr rules" );

		for ( Object o : setRules.keySet() ) {
			String destAttrName = (String) o;
			String attrVal = setRules.getProperty( destAttrName );
			
			if ( attrVal != null ) 
				newPayload.addAttr( destAttrName, attrVal );
		}
		
		logger.trace( "New payload after sets: " + newPayload.toStringRaw() );
	}
	
	private void applyValueMaps( JsonObject srcObj, WritableJsonObject newPayload, List<ValueMap> valueMaps ) {
		if ( valueMaps == null )
			return;
		
		logger.trace( "Applying value maps" );
		
		for ( ValueMap vmap : valueMaps ) {
			String inAttr = vmap.getInattr();
			String inValue = srcObj.get( inAttr );
			
			if ( inAttr == null || inAttr.isEmpty() )
				logger.trace( inAttr + " is null or empty" );
			else {
				String outval = vmap.applyMapping( inValue );
				
				if ( outval != null ) {
					logger.trace( "Setting " + inAttr + " to " + outval );
					newPayload.addAttr( vmap.getOutattr(), outval );
				}
			}
		}
	}
	
	private void applyMapAttrs( JsonObject srcObj, WritableJsonObject newPayload, List<ColumnMap> mapRules ) {
		logger.trace( "Applying map attr rules" );
		boolean retval = false;
		
		for ( ColumnMap mapRule : mapRules ) {
			String origVal = srcObj.get( mapRule.srcAttr );
			if ( origVal != null ) {
				String attrVal;
				if ( mapRule.pattern != null )
					attrVal = mapRule.applyPattern( origVal );
				else
					attrVal = origVal;
					
				if ( attrVal != null ) {
					logger.trace( "Setting '" + mapRule.destAttr + "' to '" + attrVal );
					newPayload.addAttr( mapRule.destAttr, attrVal );
				}
				else
					logger.warn( "Value '" + origVal + "does mot match pattern " + mapRule.patternStr + " Not setting" );
			}
			else
				logger.trace( "Null value for " + mapRule.destAttr + " in config" );
		}

		logger.trace( "New payload after maps: " + newPayload.toStringRaw());
	}
	
	private void applyFormatRules( JsonObject srcObj, WritableJsonObject newPayload, Properties formatRules ) {
		if ( formatRules == null )   // No format rules
			return;
		
		logger.trace( "Applying format rules" );
		
		for ( Object o : formatRules.keySet() ) {
			String destAttr = (String) o;
			String formatExpr = formatRules.getProperty( destAttr );
			
			String result = formatExpr;
			
			Matcher matcher = formatPattern.matcher( formatExpr );
			
			boolean hasError = false;
			while (matcher.find()) {
				String token = matcher.group(1);
				
				// This can either be an attribute substitution or a function execution
				String replaceVal;
				
				logger.trace( "Evaluating token " + token );
				if ( token.startsWith( "$fn_" ) ) 
					replaceVal = evalFn( token, srcObj, newPayload );
				else
					replaceVal = getVarSubst( token, srcObj, newPayload );
			    
			    if ( replaceVal == null ) {
			    	hasError = true;
			    	replaceVal = "<'" + token + "'> not found";
			    }
			    
		    	result = result.replace( "${" + token + "}", replaceVal );
			}

			if ( !hasError ) {
				logger.trace( "Setting " + destAttr + " to '" + result + "'" );
				newPayload.addAttr( destAttr, result );
			}
			else 
				logger.warn( "Incomplete format evaluation for '" + destAttr + "': '" + result + "'" );
		}
		
		//logger.trace( "New payload after format: " + newPayload.toStringRaw() );
	}
	
	private String evalFn( String formatExpr, JsonObject srcObj, JsonObject newPayload ) {
		String retval = null;
		
		logger.trace( "Evaluating expression '" + formatExpr + "'" );
		int lpIdx = formatExpr.indexOf( '(' );
		int rpIdx = formatExpr.indexOf( ')' );
		
		if ( lpIdx == -1 || rpIdx == -1 )
			return null;
		
		String fnName = formatExpr.substring( 4, lpIdx );
		String parmStr = ( formatExpr.substring( lpIdx + 1, rpIdx )).trim();
		String[] parmAttrs = parmStr.split( "," );

		List<String> parmValues = new ArrayList<String>();
		for ( String parm : parmAttrs ) {
			String value = getVarSubst( parm.trim(), srcObj, newPayload) ;
			parmValues.add( value );
		}
		
		logger.trace( "Evaluting '" + fnName + " with " + parmValues.toString() );
		if ( "shortName".equalsIgnoreCase( fnName ))
			retval = getShortName( parmValues );

		return retval;
	}

	private String getVarSubst( String attrName, JsonObject srcObj, JsonObject newPayload ) {
		String value = srcObj.get( attrName );
		if ( value == null ) {
			value = newPayload.get( attrName );
			if ( value == null ) {
				logger.warn( "getVarSubst: Unable to resolve attribute '" + attrName + "'" );
				return null;
			}
		}
		return value;
	}
		
	private String getShortName( List<String> parmValues ) {
		String hostName = parmValues.get( 0 );
		
		int perIdx = hostName.indexOf( '.' );
		if ( perIdx == -1 )
			return hostName;
		else
			return hostName.substring( 0, perIdx );
	}
}
 
