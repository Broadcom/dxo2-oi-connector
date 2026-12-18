package com.ca.field.connector.normalize;

import java.util.*;
import java.util.regex.*;
import java.util.concurrent.atomic.*;

import org.jdom2.*;
import org.apache.log4j.*;

import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.utils.BooleanRef;
import com.ca.field.connector.config.*;

public class Normalizer {

	static Logger logger = LogManager.getLogger( Normalizer.class);
	
	ConnectorConfig connCfg;
	Element configData;
	String evtSource, ruleName;
	Boolean postInv = null;
	Boolean useAlertKey = null;
	
	//Map<String, List<MatchRule>> matchRules;
	List<MatchRule> matchRules;
	List<ColumnMap> columnMaps;
	List<Transformer> transformers;
	List<ValueMap> valueMaps;
	List<EnrichRule> enrichRules;
	List<FormatRule> formatRules;
	Map<String,String> defaultVals;
	
	public Normalizer( ConnectorConfig _conn, Element _normElem ) throws InvalidConfigurationException {
		connCfg = _conn;
		configData = _normElem;
		
		//matchRules = new HashMap<String,List<MatchRule>>();
		matchRules = new ArrayList<MatchRule>();
		columnMaps = new ArrayList<ColumnMap>();
		valueMaps = new ArrayList<ValueMap>();
		enrichRules = new ArrayList<EnrichRule>();
		formatRules = new ArrayList<FormatRule>();
		transformers = new ArrayList<Transformer>();
		defaultVals = new HashMap<String,String>();

		parseConfig();
		
		if ( "GLOBAL".equalsIgnoreCase( ruleName ) )
			connCfg.addGlobalNormalizer( evtSource, this );
		
	}
	
	class MatchRule {
		String name, attr, expr;
		Pattern pattern;
		
		public MatchRule( String _attr, String _expr ) {
			attr = _attr;
			expr = _expr;
			pattern = Pattern.compile( expr );
		}
	}

	void parseConfig() throws InvalidConfigurationException {
		evtSource = configData.getAttributeValue( "evtsource" );
		if ( evtSource == null ) {
			logger.warn( "No source specified - assuming global scope" );
			evtSource = "ALL";
		}
		ruleName = configData.getAttributeValue( "name", "" );
		
		logger.info( "Loading normalization rules for evtsource " + evtSource + ", rule name = " + ruleName );
		String postInvStr = configData.getAttributeValue( "postinv" );
		postInv = Utils.parseBoolean( postInvStr, connCfg.postInv() );
		
		if ( configData.getAttribute( "usealertkey" ) != null )
			useAlertKey = Utils.parseBoolean( configData.getAttributeValue( "usealertkey" ), null );
		
		List<Element> matchElems = configData.getChildren( "Match" );
		for ( Element elem : matchElems ) {
			String attr = elem.getAttributeValue( "attr" );
			String expr = elem.getAttributeValue( "expr" );
			if ( attr == null || expr == null )
				throw new InvalidConfigurationException( "Match rule must contain 'attr' and 'expr' attributes in Normalizer '" + getName() );
			
			/*
			List<MatchRule> rules = matchRules.get( attr );
			if ( rules == null ) {
				rules = new ArrayList<MatchRule>();
				matchRules.put( attr, rules);
			}
			*/
			
			matchRules.add( new MatchRule( attr, expr ));
		}
		
		List<Element> defaultElems = configData.getChildren( "Default" );
		for ( Element elem : defaultElems ) {
			String attr = elem.getAttributeValue( "attr" );
			String value = elem.getAttributeValue( "value" );
			if ( attr == null || value == null )
				throw new InvalidConfigurationException( "Default tag missing 'attr' or 'value' in Normalizer '" + getName() );
			
			addDefault( attr, value );
		}
		
		List<Element> columnElems = configData.getChildren( "ColumnMap" );
		for ( Element elem : columnElems ) {
			ColumnMap map = new ColumnMap( elem );
			addColumnMap( map );
		}
			
		List<Element> vmapElems = configData.getChildren( "ValueMap" );
		for ( Element elem : vmapElems )
			validateValueMap( elem );

		//2025-06-13 - Add Enrich rules
		List<Element> enrichElems = configData.getChildren( "Enrich" );
		for ( Element elem : enrichElems )
			enrichRules.add( new EnrichRule( elem ));
		
		List<Element> formatElems = configData.getChildren( "Format" );
		for ( Element elem : formatElems )
			formatRules.add( new FormatRule( elem ));
		
		List<Element> transformElems = configData.getChildren( "Transform" );
    	for ( Element transform : transformElems ) 
    		transformers.add( new Transformer( transform ));
    	
    	logger.info( formatRules.size() + " format rules added to normalizer " + getName() );
	}	
	

	public boolean matches( String evtSource, Map<String,String> map ) {
		boolean matched = false;
		
		//2025-06-15 - Fix broken logic for multiple match rules in one normalizer
		if ( this.evtSource.equals( evtSource ) && matchRules.size() > 0 ) {
			logger.trace( "Checking normalizer " + ruleName );
			matched = true;
			for ( MatchRule rule : matchRules ) {
				String attrValue = map.get( rule.attr );
				if ( attrValue != null && rule.pattern.matcher( attrValue ).matches() ) 
					logger.trace( "Matched '" + rule.attr + "' attribute rule" );
				else {
					matched = false;
					logger.trace( "No match for " + rule.attr + ", value = " + attrValue );
					break;
				}
			}
			if ( matched ) { 
				logger.debug( "Matched Normalization rule " + getName() );
			}
		}
		
		return matched;
	}
	
	public String getName() {
		return( evtSource + "(" + ruleName + ")" );
	}
	
	void addDefault( String attr, String value ) {
		defaultVals.put( attr, value);
	}
	
	void addColumnMap( ColumnMap map ) {
		columnMaps.add( map );
	}
	
	void validateValueMap( Element valMap ) {
		String inCol = valMap.getAttributeValue( "input" );
		String outCol = valMap.getAttributeValue( "output" );
		
		if ( inCol == null || outCol == null ) 
			throw new InvalidConfigurationException( "Invalid ValueMap entry - missing 'input' or 'outout'", connCfg );
		
		List<Element> valMapEntries = valMap.getChildren( "mapentry" );
		if ( valMapEntries == null )
			throw new InvalidConfigurationException( "ValueMap missing mapentry entries for " + inCol, connCfg );
		
		valueMaps.add( new ValueMap( inCol, outCol, valMapEntries ) );
		logger.info( "Added ValueMap for " + inCol + " to " + outCol );
		
	}

	public boolean doPostInv() {
		return postInv;
	}
	
	public Boolean getUseAlertKey() {
		return useAlertKey;
	}
	
	public void normalize( Map<String,String> map, Set<String> mappedAttrs, BooleanRef useAlertKeyRef ) {
		
		processCustomMappings( map, mappedAttrs );
		
		for ( String attr : defaultVals.keySet() )
			if ( map.get( attr ) == null )
				map.put( attr, defaultVals.get( attr ));
		
		for ( ColumnMap colMap : columnMaps )
			colMap.applyColumnMap( map, mappedAttrs );
		
		String colAdded;
		for ( ValueMap vmap : valueMaps ) {
			colAdded = vmap.applyMap( map );
			if ( colAdded != null )
				mappedAttrs.add( colAdded );
		}
		
		for ( EnrichRule rule : enrichRules ) 
			rule.enrich( map, mappedAttrs );
		
		for ( Transformer trans : transformers )
			trans.transform( map );
		
		//TODO remove this
		// List only mapped attributes
		if ( logger.isTraceEnabled()) {
			StringBuilder sb = new StringBuilder();
			sb.append( "Mapped attrs:" );
			for ( String attr : mappedAttrs ) 
				sb.append( " " + attr + "=" + map.get(attr) );
			logger.trace( sb.toString());
		}

		for ( FormatRule formatter : formatRules )
			formatter.applyFormat( map );

		//2025-10-22 - Check for useAlertKey override
		if ( useAlertKey != null ) 
			useAlertKeyRef.value = useAlertKey;
		
	}
	
	void processCustomMappings( Map<String,String> map, Set<String> mappedAttrs ) {
		
		Element splitElem = configData.getChild( "SplitToken" );
		if ( splitElem == null )
			return;  
		
		try {
			String inVal = map.get( splitElem.getAttributeValue( "input" ) );
			String splitChar = splitElem.getAttributeValue( "splitchar" );
			String[] valArr = inVal.split( splitChar );
			logger.trace( "splitChar = '" + splitChar +"', array size = " + valArr.length );
			
			List<Element> mapElems = splitElem.getChildren( "Map" );
			for ( Element elem : mapElems ) {
				int index = Integer.parseInt( elem.getAttributeValue( "index" ));
				String value = valArr[index-1];
				String attr = elem.getAttributeValue( "attr" );
				logger.trace( "SplitToken: setting '" + attr + "' to '" + value + "'" );
				map.put( attr, value );
			}
		}
		catch ( Exception ex ) {
			logger.warn( "Error parsing SplitToken element, unable to parse: ", ex );
		}
		
	}
}
