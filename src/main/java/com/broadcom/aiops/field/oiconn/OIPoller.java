package com.broadcom.aiops.field.oiconn;

import java.util.concurrent.*;
import java.io.*;

import org.apache.logging.log4j.*;
import com.jayway.jsonpath.*;
import com.jayway.jsonpath.spi.json.*;
import com.broadcom.aiops.field.oiconn.config.MasterConfig;
import com.broadcom.aiops.field.oiconn.connect.*;
import com.broadcom.aiops.field.oiconn.data.PolledPayload;
import com.broadcom.aiops.field.oiconn.rest.RESTConnection;

public abstract class OIPoller implements Runnable {

	static Logger logger = LogManager.getLogger( OIPoller.class );
	
	protected String name;
	protected MasterConfig config;
	protected BlockingQueue<PolledPayload> outQ;
	protected RESTConnection mdrConn;
    protected String traceLogName;
	protected BufferedWriter traceLog;
	protected Configuration jpconf;
	
	public OIPoller( String _name ) {
		name = _name;
		traceLogName = name.replace( " ", "" ) + ".out";
		jpconf = Configuration.builder().jsonProvider( new JacksonJsonNodeJsonProvider() ).options( Option.ALWAYS_RETURN_LIST ).build();
		logger.info( name + " created" );
	}
	
	public void run() {
		// Subclasses must implement or poller will do nothing
	}
	
	public boolean initialize( MasterConfig _config, BlockingQueue<PolledPayload> _outQ ) {
		config = _config;
		outQ = _outQ;
		
		logger.info( "Initializing " + getName() );

		boolean retval = true;
		
		if ( retval )
			retval = extraInit();
	
		if ( retval ) {
			mdrConn = createConnection();
			retval = ( mdrConn != null );

			try {
				traceLog = new BufferedWriter( new FileWriter( "./logs/" + traceLogName ));
				traceLog.write( "Start of Log\n\n");
			}
			catch ( IOException ex ) {
				logger.error( "Error creating " + traceLogName );
				retval = false;
			}
				
		}
		
		return retval;
	}
	
	protected abstract RESTConnection createConnection();
	
	/* Subclasses can add additional initialization by overriding this method */
	protected boolean extraInit() {
		return true;
	}
	
	public String getName() {
		return name;
	}

}
