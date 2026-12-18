package com.ca.field.connector.data;

import java.util.*;

public interface IMdrResultSet {

	public void setFilter( String filter );
	
	public Map <String,String> next() throws MdrResultSetException;
	
	public void setDataSource( AMdrDataSource _ds );
	
	public void close();
}
