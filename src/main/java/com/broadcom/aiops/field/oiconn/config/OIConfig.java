package com.broadcom.aiops.field.oiconn.config;

import java.util.*;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.InvalidConfigurationException;
import com.broadcom.aiops.field.utils.Utils;


public class OIConfig {

	static Logger logger = LogManager.getLogger( OIConfig.class );
	static ObjectMapper mapper = new ObjectMapper();
	
	Map<String,String> configMap;
	
	boolean useJarvis = false, useTAS = true;
	boolean postOk;
	String tasEndpoint, queryEndpoint;
	String tasToken, tasAuthId, cohortId;
	String proxyHost;
	Integer proxyPort;

	ObjectNode jsonObj; 
	
	public OIConfig() {
		
	}
	
	public void setJson( ObjectNode node ) {
		jsonObj = node;
	}
	
	public static OIConfig parse( ObjectNode node ) throws InvalidConfigurationException {
		OIConfig config = null;
		
		try { 
			mapper.configure( DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, true);
			config = mapper.treeToValue( node, OIConfig.class );
			config.setJson( node );
			
		}
		catch ( Exception ex ) {
			throw new InvalidConfigurationException( "Error parsing oiconfig", ex );
		}
		
		return config;
	}
	
	
	public boolean isPostok() {
	    return postOk;
	}

	public void setPostok(boolean postOk) {
	    this.postOk = postOk;
	}

	public String getTasEndpoint() {
	    return tasEndpoint;
	}

	public void setTasEndpoint(String tasEndpoint) {
	    this.tasEndpoint = tasEndpoint;
	}

	public String getQueryEndpoint() {
	    return queryEndpoint;
	}

	public void setQueryEndpoint(String queryEndpoint) {
	    this.queryEndpoint = queryEndpoint;
	}

	public String getTasToken() {
	    return tasToken;
	}

	public void setTasToken(String tasToken) {
	    this.tasToken = tasToken;
	}

	public String getTasAuthId() {
	    return tasAuthId;
	}

	public void setTasAuthId(String tasAuthId) {
	    this.tasAuthId = tasAuthId;
	}

	public String getCohortId() {
	    return cohortId;
	}

	public void setCohortId(String cohortId) {
	    this.cohortId = cohortId;
	}

	public String getProxyHost() {
	    return proxyHost;
	}

	public void setProxyHost(String proxyHost) {
	    this.proxyHost = proxyHost;
	}

	public Integer getProxyPort() {
	    return proxyPort;
	}

	public void setProxyPort(Integer proxyPort) {
	    this.proxyPort = proxyPort;
	}
	
	public void main( String[] args ) {
		
	}
}
