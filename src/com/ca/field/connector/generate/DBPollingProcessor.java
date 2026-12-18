package com.ca.field.connector.generate;

import java.sql.DriverManager;
import java.util.*;
import java.sql.*;

import commonj.sdo.DataObject;

import com.ca.field.connector.*;
import com.ca.field.connector.config.*;
import com.ca.field.util.*;

public class DBPollingProcessor extends BaseMdrProcessor {
	
	protected String dbType, dbHost, dbPort, dbName, oraSID, dbUser, dbPw;
	protected Connection dbConn;

	public DBPollingProcessor( ConnectorInstance _conn ) {
		super(_conn);
	}
	
	@Override
	public boolean initialize() throws InvalidConfigurationException {
		
		boolean retval = false;
		
		setDBParams();
		
		//TODO Currently only supports Oracle - need to add SQL server driver
		try {
			if ( "oracle".equalsIgnoreCase( dbType )) {
				Class.forName("oracle.jdbc.driver.OracleDriver").newInstance();
				dbConn = DriverManager.getConnection("jdbc:oracle:thin:@" + dbHost + ":" + dbPort + ":" + oraSID, dbUser, dbPw);
			}
			//DBConnection.setConnection( dbConn );
			retval = true;
		}
		catch (Exception ex) {
			logger.error( "Unable to connect to database = " + dbHost + ":" + dbPort + ":" + oraSID, ex );
		}
			
		return retval;
	}

	@Override
	protected Map retrieveCIsFromMDR( boolean x ) {
		// TODO Auto-generated method stub
		logger.info( "Running DBPollingProcessor.retrieveCIsFromMDR()" );
		return null;
	}
	
	protected void process() {
	}
	
	protected void setDBParams() throws InvalidConfigurationException {
		ConnectorConfig configData = conn.getConfig();
		
		dbType = configData.get( "dbType" );
		dbHost = configData.get( "dbHost" );
		dbPort = configData.get( "dbPort" );
		dbName = configData.get( "dbName" );
		oraSID = configData.get( "oraSID" );
		dbUser = configData.get( "dbUser" );
		dbPw = configData.get( "dbPw" );
		
		if ( dbType == null || dbHost == null || ( "oracle".equalsIgnoreCase( dbType ) && oraSID == null ) 
				|| dbUser == null || dbPw == null )
			throw new InvalidConfigurationException( "DB configuration information incomplete" );

		if ( !( "oracle".equalsIgnoreCase( dbType ) || "mssql".equalsIgnoreCase( dbType )) )
			throw new InvalidConfigurationException( "dbType must be either 'oracle' or 'mssql'" );
		
		if ( dbPort == null ) 
			if ( "oracle".equalsIgnoreCase( dbType ))
				dbPort = "1521";
			else
				dbPort = "1433";
		
	}

}
