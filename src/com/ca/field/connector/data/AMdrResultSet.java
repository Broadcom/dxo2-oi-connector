package com.ca.field.connector.data;

import java.util.*;

import org.apache.log4j.Logger;

public abstract class AMdrResultSet {

	AMdrDataSource ds;

	Logger logger = Logger.getLogger(getClass());
	
	public void setDataSource( AMdrDataSource _ds ) {
		ds = _ds;
	}
	
	public Map<String,String> translate( Map<String,String> map ) {
		if ( ds == null ) {
			logger.warn( "AMdrResultSet.translate : ds is null" );
			return map;
		}
		else
			return ds.translate( map );
	}
}
