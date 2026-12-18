package com.broadcom.aiops.field.oiconn.normalize;

import java.util.*;

import org.slf4j.*;

import com.broadcom.aiops.field.utils.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.RestCollectorUrl;

public class NormalizationRule {
	
	static Logger logger = LoggerFactory.getLogger( NormalizationRule.class );
	static ObjectMapper mapper = new ObjectMapper();

	String ruleName;
	ArrayNode matchCriteriaArr, reqAttrsArr;
	ObjectNode setAttrObj, mapAttrObj, formatObj;
	String copyList;
	Properties setAttrProps,formatProps;
	List<ColumnMap> columnMaps = new ArrayList<ColumnMap>();
	List<ValueMap> valueMaps = new ArrayList<ValueMap>();
	
	List<RuleMatchCriteria> matchCriteriaList;
	
	public NormalizationRule() {
	}
	
	public void initialize() throws InvalidConfigurationException {
		matchCriteriaList = new ArrayList<RuleMatchCriteria>();
		
		if ( matchCriteriaArr != null )
			for ( JsonNode node : matchCriteriaArr ) 
				matchCriteriaList.add( new RuleMatchCriteria( (ObjectNode ) node ) );
		
		setAttrProps = Utils.getPropsFromJson( setAttrObj );
		formatProps = Utils.getPropsFromJson( formatObj );
		
		// Initialize Column Maps
		if ( mapAttrObj != null ) {
			Iterator<String> iter = mapAttrObj.fieldNames();
			while ( iter.hasNext() ) {
				String attrName = iter.next();
				logger.trace( "Adding map attr rule for " + attrName );
				JsonNode node = mapAttrObj.get( attrName );
				
				ColumnMap map;
				if ( node instanceof ObjectNode ) 
					map = new ColumnMap( attrName, (ObjectNode) node );
				else
					map = new ColumnMap( attrName, node.asText() );
				columnMaps.add( map );
			}
			logger.info( "Loaded " + columnMaps.size() + " mapping rules" );
		}
		else
			logger.debug( "No mapattr entries found for rule" );
			
		//Initialize ValueMaps
		for ( ValueMap vmap : valueMaps ) 
			for ( Mapping mapping : vmap.getMappings() )
				mapping.validate();
		
		logger.info( "Loaded " + valueMaps.size() + " value maps" );
	}
	
	public String getRuleName() {
		return ruleName;
	}
	
	public void setRuleName( String name ) {
		ruleName = name;
	}
	
	// Getter for matchCriteriaArr
    public ArrayNode getMatchCriteria() {
        return matchCriteriaArr;
    }
    
    public List<RuleMatchCriteria> getMatchCriteriaAsList() {
    	return matchCriteriaList;
    }

    // Setter for matchCriteriaArr
    public void setMatchCriteria(ArrayNode matchCriteriaArr) {
        this.matchCriteriaArr = matchCriteriaArr;
    }
    
    public List<ValueMap> getValuemaps() {
    	return valueMaps;
    }

    public void setValuemaps( ArrayNode mapArr ) {
    	 valueMaps = mapper.convertValue(mapArr, mapper.getTypeFactory().constructCollectionType(List.class, ValueMap.class));
    }
    
    // Getter for setAttrObj
    public ObjectNode getSetattr() {
        return setAttrObj;
    }
    
    public Properties getSetAttrProps() {
    	return setAttrProps;
    }

    // Setter for setAttrObj
    public void setSetattr(ObjectNode setAttrObj) {
        this.setAttrObj = setAttrObj;
    }

    // Getter for mapAttrObj
    public ObjectNode getMapattr() {
        return mapAttrObj;
    }

    public List<ColumnMap> getMapAttrRules() {
    	return columnMaps;
    }
    
    // Setter for mapAttrObj
    public void setMapattr(ObjectNode mapAttrObj) {
        this.mapAttrObj = mapAttrObj;
    }

    // Getter for formatObj
    public ObjectNode getFormat() {
        return formatObj;
    }
    
    public Properties getFormatProps() {
    	return formatProps;
    }

    // Setter for formatObj
    public void setFormat(ObjectNode formatObj) {
        this.formatObj = formatObj;
    }

    // Getter for copyList
    public String getCopylist() {
        return copyList;
    }

    // Setter for copyList
    public void setCopylist(String copyList) {
        this.copyList = copyList;
    }
    
    public void setReqattrs(ArrayNode reqAttrs ) {
    	this.reqAttrsArr = reqAttrs;
    }
    
    public ArrayNode getReqattrs() {
    	return reqAttrsArr;
    }
}
