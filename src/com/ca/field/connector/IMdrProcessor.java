package com.ca.field.connector;

import java.util.Collection;

import com.ca.field.connector.data.IMdrDataSource;
import com.ca.field.connector.config.*;
import commonj.sdo.DataObject;

public interface IMdrProcessor extends Runnable {
	
	public boolean initialize();
	public boolean isInitialized();
	public IMdrDataSource initDataSource( ConnectorConfig cfgData );
	public Collection<DataObject> getAllCIs();
	public Collection<DataObject> getAllAlerts();
	public String getConnName();
	public void shutdown();
	public boolean hasAlert( String alertID );
	public boolean clearAlertSB( String alertID );
	
}
