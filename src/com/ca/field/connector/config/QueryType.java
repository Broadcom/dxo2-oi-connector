package com.ca.field.connector.config;

public enum QueryType {
	
	CI_INITIAL("ci_initial"),		// Initial Poll of CIs
	CI_UPDATE("ci_update"),			// CI Update Poll 
	ALERT_INITIAL("alert_initial"),	// Initaial Poll of Allerts
	ALERT_UPDATE("alert_update");	// New Alerts

	private String cfgStr;
	
	QueryType( String str ) {
		cfgStr = str;
	}

	public static QueryType extractType( String str ) {
		if ( str != null )
			for	( QueryType type : QueryType.values() )
				if ( str.equalsIgnoreCase( type.cfgStr ) )
					return type;
		
		return null;
	}

}
