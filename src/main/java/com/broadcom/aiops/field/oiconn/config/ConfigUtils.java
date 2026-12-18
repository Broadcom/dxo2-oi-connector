package com.broadcom.aiops.field.oiconn.config;

import java.io.*;
import java.util.*;
import java.util.regex.*;

import org.slf4j.*;
import org.jdom2.*;
import org.jdom2.input.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import com.broadcom.aiops.field.utils.*;

public class ConfigUtils {
	
	public static Logger logger = LoggerFactory.getLogger( ConfigUtils.class );
	
	private static Pattern urlTokenPattern = Pattern.compile( "(?<!\\\\)\\{([^}]*)(?<!\\\\)\\}" ); 
	
	public static File locateConfigFile( String configFileName ) {
		File configFile; 
		
		configFile = new File( configFileName );
		if ( !configFile.exists() ) {
			configFile = new File( "./config/" + configFileName );
			if ( !configFile.exists() ) 
				configFile = null;
		}

		return configFile;
	}

	public static JsonNode loadAndParseYaml( String configFileName ) throws InvalidConfigurationException {
		ObjectMapper mapper = new ObjectMapper( new YAMLFactory() );
		JsonNode rootNode = null;
		
		// Find the configfile
		File configFile = locateConfigFile( configFileName );
		if ( configFile == null ) {
			throw new InvalidConfigurationException( "Unable to locate file " + configFileName );
		}
		
		// Load and parse config file
		try {
			logger.info( "Loading config file " + configFile.getCanonicalPath() );
			rootNode = mapper.readTree( configFile );
		}
		catch ( JsonProcessingException ex ) {
			logger.error( "Json Parsing error in config file " + ex.getMessage(), ex );
		}
		catch ( IOException ex ) {
			logger.error( "I/O error reading config file " + ex.getMessage() );
		}
		
		if ( rootNode == null ) 
			throw new InvalidConfigurationException( "Unable to load config" );
		
		return rootNode;
	}
	
	public static Document loadAndParseXml( String configFileName ) throws InvalidConfigurationException {
		File configFile = locateConfigFile( configFileName );

		Document docRoot = null;
		if ( configFile == null )
			throw new InvalidConfigurationException( "Unable to locate file " + configFileName );
		try {
			logger.info( "Loading config file " + configFile.getCanonicalPath() );
			docRoot = ( new SAXBuilder()).build( configFile );
		}
		catch ( Exception ex )  {
			logger.error( "Error reading config file: " + ex.getMessage(), ex );
		}
		
		if ( docRoot == null )
			throw new InvalidConfigurationException( "Unable to load config" );
		
		return docRoot;
		
	}
	
	public static String expandUrl( String urlTempl, Properties props ) {
		Matcher matcher = urlTokenPattern.matcher( urlTempl );
		
		String result = urlTempl;
		boolean hasError = false;
		while (matcher.find()) {
			String token = matcher.group(1);
		    String replaceVal = props.getProperty( token );
		    
		    if ( replaceVal == null ) {
		    	hasError = true;
		    	replaceVal = "<'" + token + ">' not found";
		    }
	    	result = result.replace( "{" + token + "}", replaceVal );
		}
		
		logger.debug( "Tokenized url: " + result );
		
		if ( hasError ) {
			logger.error( "Error resolving tokens in url: " + result );
			result = null;
		}
		
		return result;
	}
	
	
}
