package com.ca.field.connector.data;

import java.util.*;

public interface IMdrDataSource {
	
	public boolean initialize();
	
	public IMdrResultSet getCIs( boolean getAll );
	
	public IMdrResultSet getAlerts();
	
	public IMdrResultSet getNewAlerts();
	
	public String getKeyVal( Map<String,String> map );

}
