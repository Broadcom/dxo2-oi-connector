package com.broadcom.aiops.field.oiconn.connect;

import java.io.*;
import java.util.*;

// Using old 3.1 client for simplicity
import org.apache.commons.httpclient.*;
import org.apache.commons.httpclient.methods.*;
import org.apache.logging.log4j.*;

import com.broadcom.aiops.field.oiconn.data.JarvisDocument;
import com.broadcom.aiops.field.oiconn.rest.RESTConnection;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.core.*;


public class JarvisConnection extends RESTConnection {
	
	static final Logger logger = LogManager.getLogger( RESTConnection.class );
	
	HttpClient httpClient;
	String baseURI;
	Header[] headers;
	int connectErrors = 0;
	String tenantID;
	
	public JarvisConnection( String _baseURI ) {
		super( _baseURI, null);
	}
	
	public JarvisConnection( String _baseURI, String _tenantID ) {
		super( _baseURI, _tenantID );
		
		/*
		//Initialize HTTP client

		httpClient = new HttpClient();
		httpClient.getHttpConnectionManager().getParams().setConnectionTimeout( 30000 );

		// Create headers we can reuse for GET/POST requests
		headers = new Header[1];
		headers[0] = new Header( "Content-Type", "application/json" );
		*/
	}
	
	protected void setTestURI() {
		testURI = "/health";
	}

	/*
	public boolean testConnect() {
		boolean retval = false;
		
		BufferedReader reader = null;
	
		// Test connectivity to Jarvis
		//System.out.println( "Attempting to connect to Jarvis at " + baseURI );
		GetMethod get = new GetMethod( baseURI + "/health" );
		
		for ( Header h : headers )
			get.setRequestHeader( h );

		try {
			logger.debug( "Attempting to connect to Jarvis at " + baseURI + "/health" );
			synchronized( httpClient ) {
				//resp = httpClient.execute( get );
				int status = httpClient.executeMethod( get );
				
				logger.debug( "HTTP Status - " + status );
				if ( status >= 200 && status <= 300 ) { 
					retval = true;
					if ( connectErrors > 0 )
						logger.info( "Connected to Jarvis" );
					connectErrors = 0;
				}
					
				if ( logger.isTraceEnabled() ) {
					reader = new BufferedReader( new InputStreamReader( get.getResponseBodyAsStream() ));
					
					String line;
					while ( (line = reader.readLine()) != null )
						logger.trace( line );
					
				}
			}
		}
		catch ( IOException ex ) {
			String msg = "Error connecting to " + baseURI;
			logger.error( msg, ex );
		}
		finally {
			try {
				if ( reader != null )
					reader.close();
				if ( get != null )
					get.releaseConnection();
			}
			catch ( Exception ex ) {
				logger.error( "Error closing reader/response: " + ex.getMessage() );
			}
		}

		return retval;		
	}
	*/
	
	public boolean postDocument( JarvisDocument jvdoc, String timestamp ) {
		boolean retVal = false;
		
		try { 
			ObjectNode docRoot = jvdoc.getDocument();
			
			ObjectWriter ow = new ObjectMapper().writer().withDefaultPrettyPrinter();
			
			String jsonBody = ow.writeValueAsString( docRoot );
			System.out.println( jsonBody );
			
			
			PostMethod request = new PostMethod( baseURI + "/ingestion" );
			
			for ( Header h : headers )
				request.setRequestHeader( h );
			
			InputStream instr = null;
			
			try {
				logger.info( "Posting to Jarvis at " + baseURI + "/ingestion, timestamp = " + timestamp );
				StringRequestEntity entity = new StringRequestEntity( jsonBody, "application/json", "UTF-8" );
				request.setRequestEntity( entity );
				synchronized (httpClient) {
					int status = httpClient.executeMethod( request );
					
					instr = request.getResponseBodyAsStream();
					if ( status >= 200 && status < 300 ) {
						logger.info( "Successfully posted to Jarvis, status = " + status );
					}
					else {
						logger.error( "Error posting to Jarvis, statusline = " + request.getStatusLine() );
						BufferedReader reader = new BufferedReader( new InputStreamReader( instr ) );
						
						String line;
						while ( (line = reader.readLine()) != null )
							System.out.println( line );
					}
					
					if ( instr != null ) {
						instr.close();
					}		
				}
			}
			catch ( IOException ex ) {
				logger.error( "Unable to post to Jarvis: " + ex.getMessage(), ex );
			}
			finally {
				if ( request != null )
					request.releaseConnection();
			}
		}
		catch ( Exception ex ) {
			logger.error( ex );
		}

		return retVal;
	}
	
	public String executeDasQuery( String index, NameValuePair[] queryParms ) {
		InputStream instr = null;
		StringBuffer sb = new StringBuffer();
		
		String fullUri = baseURI + "/das/ao/" + tenantID + "/" + index;
		
		logger.info( "Executing DAS query " + fullUri );

		GetMethod get = new GetMethod( fullUri );
		get.setQueryString( queryParms );;
		
		for ( Header h : headers )
			get.setRequestHeader( h );

		try {
			logger.debug( "Attempting to connect to Jarvis at " + fullUri );
			for ( int j = 0; j < queryParms.length; ++j )
				logger.debug( queryParms[j].toString() );

			synchronized( httpClient ) {
				int status = httpClient.executeMethod( get );			
				logger.debug( "HTTP Status - " + status );
				instr = get.getResponseBodyAsStream();

				if ( status >= 200 && status <= 300 ) { 
					logger.info( "Successfully queried Jarvis, status = " + status );
				}
				else {
					logger.error( "Error querying, statusline = " + get.getStatusLine() );
				}

				BufferedReader reader = new BufferedReader( new InputStreamReader( instr ) );
				
				String line;
				while ( (line = reader.readLine()) != null ) {
					sb.append( line );
					//System.out.println( line );
				}
				
				if ( instr != null ) {
					instr.close();
				}		
			}
		}
		catch ( IOException ex ) {
			logger.error( "Unable to post to Elastic: " + ex.getMessage(), ex );
		}
		finally {
			if ( get != null )
				get.releaseConnection();
		}

		return sb.toString();
	}
}
