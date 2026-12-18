package com.ca.field.connector.config;

public enum ConnectorType {
	BASE("base"),		// Base Connector
	CMD("script"),		// Command execution
	FILE("file"),		// File Input
	DB("db"),			// DB polling
	JAVA("Java");		// Java Connectors

	private String cfgStr;
	
	ConnectorType( String str ) {
		cfgStr = str;
	}

	public static ConnectorType extractType( String str ) {
		if ( str != null )
			for	( ConnectorType type : ConnectorType.values() )
				if ( str.equalsIgnoreCase( type.cfgStr ) )
					return type;
		
		return null;
	}
	
	public static String typeList() {
		
		return "";
		
	}
}

