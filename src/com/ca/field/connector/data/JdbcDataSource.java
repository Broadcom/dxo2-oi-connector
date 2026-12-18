package com.ca.field.connector.data;

import java.sql.*;
import java.util.*;

import org.jdom2.Element;

import com.ca.field.connector.config.*;
import com.ca.field.util.DBConnection;

public class JdbcDataSource extends AMdrDataSource {

	protected String dbType, dbHost, dbPort, dbName, oraSID, dbUser, dbPw;
	protected Connection dbConn;

	public JdbcDataSource( ConnectorConfig _config) {
		super(_config);
		// TODO Auto-generated constructor stub
	}

	@Override
	public boolean initialize() {
		
		boolean retval = false;
		
		logger.trace( "In JdbcDataSource.initialize" );
		
		try {
			setDBParams();
		}
		catch ( InvalidConfigurationException ex ) {
			logger.error( "DB configuration invalid", ex );
			return false;
		}
		
		String connStr = "";
		
		try {
			if ( "oracle".equalsIgnoreCase( dbType )) {
				Class.forName("oracle.jdbc.driver.OracleDriver").newInstance();
				connStr = "jdbc:oracle:thin:@" + dbHost + ":" + dbPort + ":" + oraSID;
			}
			else if ( "mssql".equalsIgnoreCase( dbType )) {
				Class.forName("net.sourceforge.jtds.jdbc.Driver").newInstance();
				connStr = "jdbc:jtds:sqlserver://" + dbHost + ":" + dbPort + "/" + dbName;
				//TODO Add support for 'instance'
			}

			dbConn = DriverManager.getConnection(connStr, dbUser, dbPw);
			
			for ( QueryObject qobj : configData.getQueryObjects() )
				qobj.setConnection( dbConn );
			
			retval = true;
		}
		catch (Exception ex) {
			logger.error( "Unable to connect to database using '" + connStr + "'", ex );
		}
			
		return retval;
	}

	@Override
	public IMdrResultSet connect() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public IMdrResultSet getCIs( boolean getAll ) {
		
		QueryType qType;
		qType = getAll ? QueryType.CI_INITIAL : QueryType.CI_UPDATE;

		QueryObject qobj = configData.getQueryObject( qType );
		
		if ( qobj == null ) {
			logger.error( qType + " query missing for data source" );
			return null;
		}
		
		IMdrResultSet retval = null;
		
		try {
			ResultSet rs = qobj.executeQuery();
			retval = new DBResultSet( rs );
		}
		catch ( SQLException ex ) {
			logger.error( "Error retrieving CI Data", ex );
		}
		
		return retval;
	}

	@Override
	public IMdrResultSet getAlerts() {

		QueryObject qobj = configData.getQueryObject( QueryType.ALERT_INITIAL );
		
		if ( qobj == null ) {
			logger.error( "ALERT_INITIAL query missing for data source" );
			return null;
		}
		
		IMdrResultSet retval = null;
		
		try {
			ResultSet rs = qobj.executeQuery();
			retval = new DBResultSet( rs );
		}
		catch ( SQLException ex ) {
			logger.error( "Error retrieving Alert Data", ex );
		}
		
		return retval;
	}

	@Override
	public IMdrResultSet getNewAlerts() {

		QueryObject qobj = configData.getQueryObject( QueryType.ALERT_UPDATE );
		
		if ( qobj == null ) {
			logger.error( "ALERT_UPDATE query missing for data source" );
			return null;
		}
		
		IMdrResultSet retval = null;
		
		try {
			ResultSet rs = qobj.executeQuery();
			retval = new DBResultSet( rs );
		}
		catch ( SQLException ex ) {
			logger.error( "Error retrieving Alert Data", ex );
		}
		
		return retval;
		
	}
	
	public IMdrResultSet executeQuery( String query ) {
		DBResultSet reader = null;
		
		try {
			if ( dbConn == null ) 
				throw new SQLException( "Connection is null" );
			
			Statement stmt = dbConn.createStatement();
			ResultSet rs = stmt.executeQuery( query );
			reader = new DBResultSet( rs );
			
		}
		catch ( SQLException ex ) {
			logger.error( "JDBCDataSource: unable to executeQuery due to SQLException" );
			if ( logger.isDebugEnabled() )
				logger.error ( ex );
		}
		
		return reader;
	}
	
	public Connection getConnection() {
		return dbConn;
	}

	protected void setDBParams() throws InvalidConfigurationException {	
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
