package com.ca.field.connector.snmp;

import java.util.*;

import org.jdom2.*;

import org.apache.log4j.*;

import com.ca.field.connector.config.*;

public class SNMPSource {
	
	Logger logger = Logger.getLogger( getClass() );
	
	String sourceTag;
	String oidPrefix;
	String enterpriseOID;
	
	Map<String,String> oidMap = new HashMap<String,String>();
	
	static final String[] sourceAttrs = { "tag", "oidprefix", "snmp_enterprise_oid" };
	static final String[] oidAttrs = { "suffix", "attr" };
	
	public SNMPSource( Element configData ) throws InvalidConfigurationException {
		ConnectorConfig.checkAttributes( configData, sourceAttrs );
		
		sourceTag = configData.getAttributeValue( "tag" );
		oidPrefix = configData.getAttributeValue( "oidprefix" );
		enterpriseOID = configData.getAttributeValue( "snmp_enterprise_oid" );
		
		List<Element> rawoids = configData.getChildren( "OIDMap" );
		
		if ( rawoids.size() == 0 )
			throw new InvalidConfigurationException( "Missing OIDMap entries for SNMPSource '" + sourceTag + "'" );
		
		logger.info( "Assing SNMP Source " + sourceTag + " with OID prefix " + oidPrefix );
		
		String oidstr;
		for ( Element oidmap : rawoids ) {
			ConnectorConfig.checkAttributes( oidmap, oidAttrs );
			oidstr = oidPrefix + oidmap.getAttributeValue( "suffix" );
			oidMap.put( oidstr, oidmap.getAttributeValue( "attr" ));
		}
				
	}
	
	public String getTag() {
		return sourceTag;
	}
	
	public String getAttr( String oid ) {
		return oidMap.get( oid );
	}
	
	public Map<String,String> getOidMap() {
		return oidMap;
	}
	
	public String getPrefix() {
		return oidPrefix;
	}
	
	public String getEntepriseOID() {
		return enterpriseOID;
	}

}
