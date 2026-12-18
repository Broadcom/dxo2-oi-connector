package com.broadcom.aiops.dxoi.connect;
import java.io.*;
import java.util.*;

// Using old 3.1 client for simplicity
import org.apache.commons.httpclient.*;
import org.apache.commons.httpclient.methods.*;

import org.apache.log4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.core.*;

public class RESTConnection {
	
	protected Logger logger = Logger.getLogger(getClass());
	
	HttpClient httpClient;
	String baseURI;
	//Header[] headers;
	List<Header> headers = new ArrayList<Header>();
	int connectErrors = 0;
	String tenantID = null;
	String testURI = null;
	boolean testUsePost = false;
	boolean headersAdded = false;
	String contentType;
	StringBuffer lastResponseData;
	int lastStatus;
	
	public RESTConnection( String _baseURI ) {
		this( _baseURI, null );
	}
	
	public RESTConnection( String _baseURI, String _tenantID ) {
		this( _baseURI, _tenantID, "application/json" );
	}
	
	public RESTConnection( String _baseURI, String _tenantID, String _contentType ) {
		baseURI = _baseURI;
		tenantID = _tenantID;
		contentType = _contentType;

		//Initialize HTTP client
		httpClient = new HttpClient();
		httpClient.getHttpConnectionManager().getParams().setConnectionTimeout( 30000 );
		//JJM 2025-08-07/2025-10-10 - Add socket timeout as well
		httpClient.getParams().setSoTimeout( 60000 );
		
		// Create headers we can reuse for GET/POST requests
		//headers = new Header[1];
		//headers[0] = new Header( "Content-Type", "application/json" );

		setContentType( _contentType );
		
		setTestURI();
	}
		
	// Subclasses should override this method
    void setTestURI() {}
    
    void setContentType( String contentType ) {
		logger.debug( "Content-Type: " + contentType );
		headers.add( new Header( "Content-Type", contentType ) );
    }
    
	void addHeaders() {
	}
	
	public boolean testConnect() {
		boolean retval = false;
		
		BufferedReader reader = null;
		HttpMethodBase request;
	
		// Return true (no test) if testUri not set
		if ( testURI == null )
			return true;
		
		// Test connectivity to Jarvis
		//System.out.println( "Attempting to connect to Jarvis at " + baseURI );
		
		if ( !headersAdded ) {
			addHeaders();
			headersAdded = true;
		}
		
		if ( testUsePost )
			request = new PostMethod( baseURI + testURI );
		else
			request = new GetMethod( baseURI + testURI );
		
		for ( Header h : headers ) {
			request.setRequestHeader( h );
			if ( logger.isTraceEnabled() )
				logger.trace( h.toString() );
		}

		try {
			logger.debug( "Attempting to connect at " + baseURI + testURI );
			synchronized( httpClient ) {
				//resp = httpClient.execute( get );
				int status = httpClient.executeMethod( request );
				
				logger.debug( "HTTP Status - " + status );
				if ( status >= 200 && status <= 300 ) { 
					retval = true;
				}
					
				if ( logger.isTraceEnabled() ) {
					reader = new BufferedReader( new InputStreamReader( request.getResponseBodyAsStream() ));
					
					String line;
					while ( (line = reader.readLine()) != null )
						logger.trace( line );					
				}
			}
		}
		catch ( IOException ex ) {
			String msg = "Error connecting to " + baseURI + testURI;
			logger.error( msg, ex );
		}
		finally {
			try {
				if ( reader != null )
					reader.close();
				if ( request != null )
					request.releaseConnection();
			}
			catch ( Exception ex ) {
				logger.error( "Error closing reader/response: " + ex.getMessage() );
			}
		}

		return retval;		
	}
	
	public void addHeader( String attr, String value ) {
		headers.add( new Header( attr, value) );
	}
	
	public boolean callAPI( String addURI, String queryBody ) {
		return callAPI( addURI, queryBody, false );
	}
	
	public boolean callAPI( String addURI, String queryBody, boolean isPut ) {
		boolean retval = false;
		
		String fullURI = baseURI + addURI;

		if ( !headersAdded ) {
			addHeaders();
			headersAdded = true;
		}
				
		EntityEnclosingMethod request;
		if ( isPut )
			request = new PutMethod( fullURI );
		else
			request = new PostMethod( fullURI );

		try {
			StringRequestEntity entity = new StringRequestEntity( queryBody, contentType, "UTF-8" );
			request.setRequestEntity( entity );
			
			logger.debug( "Executing post request to " + fullURI );
			logger.trace( "Query Body = " + queryBody );
			
			retval = executeRequest( request );
		}
		catch ( UnsupportedEncodingException ex ) {
			logger.error( ex );
		}
		
		return retval;
	}
	
	public boolean executeGet( String addURI, NameValuePair[] queryParms ) {
		String fullURI = baseURI + addURI;;
		
		GetMethod get = new GetMethod( fullURI );
		if ( queryParms != null )
			get.setQueryString( queryParms );

		logger.info( "Executing GET request " + fullURI );
		
		return executeRequest( get );
	}
	
	protected boolean executeRequest( HttpMethodBase request ) {
		boolean success = false;
		
		lastResponseData = new StringBuffer();
		
		try { 			
			for ( Header h : headers )
				request.setRequestHeader( h );
			
			InputStream instr = null;
			
			int retryCnt = 5;
			
			while ( !success && retryCnt > 0 ) {
				try {
					synchronized (httpClient) {
						--retryCnt;
						lastStatus = httpClient.executeMethod( request );
						
						instr = request.getResponseBodyAsStream();
						if ( lastStatus >= 200 && lastStatus < 300 ) {
							logger.debug( "Successfully executed REST request, status = " + lastStatus );
							success = true;
						}
						else {
							logger.error( "Error in REST request, statusline = " + request.getStatusLine() );
						}
	
						BufferedReader reader = new BufferedReader( new InputStreamReader( instr ) );
						
						String line;
						while ( (line = reader.readLine()) != null ) {
							lastResponseData.append( line );
							//System.out.println( line );
						}
						logger.debug( "Size of result body = " + lastResponseData.length() );
						if ( !success )
							logger.error( lastResponseData );
						
						if ( instr != null ) {
							instr.close();
						}		
					}
				}
				catch ( javax.net.ssl.SSLHandshakeException sslex ) {
					if ( retryCnt > 0 )
						logger.warn( sslex.getMessage() + " - retrying" );
					else
						logger.error( "REST request failure " + sslex.getMessage(), sslex );
				}
				catch ( IOException ex ) {
					logger.error( "REST request failure " + ex.getMessage(), ex );
				}
			}
		}
		catch ( Exception ex ) {
			logger.error( "Unknown error", ex );
		}

		if ( request != null )
			request.releaseConnection();
		
		return success;
	}

	public String getResponse() {
		return lastResponseData.toString();
	}
	
	public JsonNode getResponseAsJson() {
		JsonNode jsonResult = null;
		
		String strResult = getResponse();
		
		if ( lastResponseData != null ) {
			ObjectMapper mapper = new ObjectMapper();
			logger.debug( "Size of response body = " + lastResponseData.length());

			try { 
				jsonResult = mapper.readTree( strResult.getBytes() );
				logger.trace( strResult );		
			}
			catch ( IOException ex ) {
				logger.error( "Error converting result to JSON", ex );
				logger.error( "String result : " +strResult );
			}
		}

		return jsonResult;
	}
	
	public int getRespStatus() {
		return lastStatus;
	}
	
}
