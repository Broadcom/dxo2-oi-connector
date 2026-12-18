package com.ca.field.connector.config;

public enum FormatType {
	
	XML("xml"),				
	CSV("csv"),		
	NAMEVALUE("namevalue");	

	private String cfgStr;
	
	FormatType( String str ) {
		cfgStr = str;
	}

	public static FormatType extractType( String str ) {
		if ( str != null )
			for	( FormatType type : FormatType.values() )
				if ( str.equalsIgnoreCase( type.cfgStr ) )
					return type;
		
		return null;
	}
	
	public static String typeList() {
		
		return "";
		
	}

}
