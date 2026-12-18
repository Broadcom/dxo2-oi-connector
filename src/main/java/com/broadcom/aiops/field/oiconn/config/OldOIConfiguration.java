package com.broadcom.aiops.field.oiconn.config;

import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;

import com.broadcom.aiops.field.utils.InvalidConfigurationException;
import com.broadcom.aiops.field.utils.Utils;

public class OldOIConfiguration {

	static Logger logger = LoggerFactory.getLogger( OldOIConfiguration.class );
	static ObjectMapper mapper = new ObjectMapper();
	
	
	Map<String,String> configMap;
	
	boolean postOk, useJarvis = false, useTAS = true;
	String tasEndpoint, queryEndpoint, svcmgmtEndpoint;
	String tasToken, tasAuthId, cohortId;
	String proxyHost;
	Integer proxyPort;
	
	
	public OldOIConfiguration() {
	}
	
	public OldOIConfiguration( Map<String,String> _config ) throws InvalidConfigurationException {
		configMap = _config;
		
		parseConfig();
	}
	
	public OldOIConfiguration( Properties props ) throws InvalidConfigurationException {
        configMap = new HashMap<String,String>();
        props.forEach((key, value) -> configMap.put(String.valueOf(key), String.valueOf(value)));
        logger.debug( "configMap = " + configMap.toString() );
        
        parseConfig();
	}
	
	
	public static OldOIConfiguration parse( JsonNode node ) throws InvalidConfigurationException {
		OldOIConfiguration config = null;
		
		try { 
			config = mapper.treeToValue( node, OldOIConfiguration.class );
			
		}
		catch ( Exception ex ) {
			throw new InvalidConfigurationException( "Error parsing oiconfig", ex );
		}
		
		return config;
	}
	
	void parseConfig() throws InvalidConfigurationException {
		try {
			postOk = Utils.parseBoolean( configMap.get( "postok" ), false );
						
			/*
			String jarvisconn = configMap.get( "jarvisconn" );
			useJarvis = ( jarvisconn != null && jarvisconn.equalsIgnoreCase( "true" ));
			jarvisroute = configMap.get( "jarvisroute" );
			*/
			
			tasEndpoint = configMap.get( "tasendpoint" );
			tasToken = configMap.get( "tastoken" );
			tasAuthId = configMap.get( "tasauthid" );
			queryEndpoint = configMap.get( "alarmendpoint" );
			
			//saToken = configMap.get( "satoken" );
			
			//svcmgmtroute = configMap.get( "svcmgmtroute" );
			cohortId = configMap.get( "cohort_id" );
			//svcPostUrl = svcmgmtroute + "/service/saveAndUpdate/" + tenantID;
			
			proxyHost = configMap.get( "proxyhost" );
			String proxyPortStr = configMap.get( "proxyport" );
			
			if ( proxyHost != null && proxyPortStr != null ) {
				try { 
					proxyPort = Integer.parseInt( proxyPortStr );
				}
				catch ( NumberFormatException ex ) {
					logger.error( "Invalid value for proxyport - must be integer" );
					proxyHost = null;
				}
			}
			
			/*
			serverPortProp = configMap.get( "listenport" );
			
			if ( serverPortProp != null ) {
				try {
					serverPort = Integer.parseInt( serverPortProp );
					String serverConfigFile = configMap.get( "servercfgfile" );
					if ( serverConfigFile ==  null )
						serverConfigFile = "oiaccel-server.xml";
					serverConfig = loadServerConfig( serverConfigFile );
					if ( serverConfig == null ) {
						logger.error( "Server configuration invalid - not starting - check " + serverConfigFile + " for errors" );
						System.exit(-1);
					}
					else 
						serverOK = true;
				}
				catch ( NumberFormatException ex ) {
					serverPort = 0;
					logger.warn( "Server port '" + serverPortProp + " - is invalid.  Not starting" );
				}
			}
			*/
			
			if ( tasEndpoint == null || tasToken == null ) 
				throw new InvalidConfigurationException( "'tasEndpoint' and 'tasToken' are required in OldOIConfiguration tag" );
			
			if ( useJarvis ) 
				logger.info( "Using query endpoint = " + queryEndpoint );
			if ( useTAS ) 
				logger.info( "Using TAS endpoint = " + tasEndpoint );
			//logger.info( "Using svcmgmtroute = " + svcmgmtEndpoint );
		}
		catch ( Exception ex ) {
			throw new InvalidConfigurationException( "Invalid OI configuration", ex );
		}
	}
	
	public Properties getWebHookProps() {
		Properties props = new Properties();
		
		props.put( "postok", postOk ? "true" : "false" );
		props.put( "oi_endpoint", tasEndpoint );
		props.put( "oi_token", tasToken );
		props.put( "oi_cohortid", cohortId );
		props.put( "oi_alarm_endpoint", queryEndpoint);
		
		return props;
	}

	public void setPostOk( boolean val ) {
		postOk = val;
	}
	
	public boolean isPostOk() {
		return postOk;
	}

	public void setTasEndpoint( String endpoint ) {
		tasEndpoint = endpoint;
	}
	
	public String getTasEndpoint() {
		return tasEndpoint;
	}
	
	public String getTASEndpoint() {
		return tasEndpoint;
	}
	
	public void setQueryEndpoint( String endpoint ) {
		queryEndpoint = endpoint;
	}
	
	public String getQueryEndpoint() {
		return queryEndpoint;
	}
	
	public void setTasToken( String token ) {
		tasToken = token;
	}
	
	public String getTasToken() {
		return tasToken;
	}
	
	public String getTASToken() {
		return tasToken;
	}
	
	public void setProxyHost( String host ) {
		proxyHost = host;
	}
	
	public void setProxyPort( Integer port ) {
		proxyPort = port;
	}
	
	public String getProxyHost() {
		return proxyHost;
	}
	
	public Integer getProxyPort() {
		return proxyPort;
	}
	
	public void setCohortId( String id ) {
		cohortId = id;
	}
	
	public String getCohordId() {
		return cohortId;
	}
	
}
