package com.ca.field.connector.config;

import java.util.EnumSet;

public class InvalidConfigurationException extends RuntimeException {
	
    public InvalidConfigurationException(String message) {
        super(message);
    }
    
    public InvalidConfigurationException( String message, Throwable ex ) {
    	super( message, ex );
    }
    
    public InvalidConfigurationException( String message, ConnectorConfig conn ) {
    	super(message + " for connector '" + conn.id + "'" );
    }
    
    public InvalidConfigurationException( String message, ConnectorConfig conn, String validTypes ) {
    	super( message + " for connector '" + conn.id + "'. Valid types are " + validTypes );
    	
    }
    
}
