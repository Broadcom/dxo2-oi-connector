package com.broadcom.aiops.field.oiconn.rest;
import java.io.*;

import java.util.*;

// Using old 3.1 client for simplicity
import org.apache.commons.httpclient.*;
import org.apache.commons.httpclient.methods.*;
import org.apache.commons.httpclient.protocol.Protocol;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.*;

public class RESTConnection {
	
	Logger logger = LogManager.getLogger( RESTConnection.class );
	
	HttpClient httpClient;

	protected String baseURI;
	protected List<Header> headers = new ArrayList<Header>();
	protected String testURI = null;
	
	int connectErrors = 0;
	String tenantID;
	boolean testUsePost = false;
	boolean headersAdded = false;
	String lastResponseData;
	int lastStatus;
	
	public RESTConnection( String _baseURI ) {
		this( _baseURI, null, false);
	}
	
	public RESTConnection( String _baseURI, String _tenantID ) {
		this( _baseURI, null, false );
	}

	public RESTConnection( String _baseURI, boolean trustAllCerts ) {
	    this( _baseURI, null, trustAllCerts );
	}
	
	public RESTConnection( String _baseURI, String _tenantID, boolean trustAllCerts ) {
		this( _baseURI, _tenantID, null, null, trustAllCerts );
	}
		
	public RESTConnection( String _baseURI, String _tenantID, String proxyHost, Integer proxyPort, boolean trustAllCerts ) {
		baseURI = _baseURI;
		tenantID = _tenantID;
		
		// Add support for "trust all certs" to get around self-signed certs
		if ( trustAllCerts ) {
	        Protocol easyhttps = new Protocol("https", new TrustAllSSLProtocolSocketFactory(), 443);
	        Protocol.registerProtocol("https", easyhttps);
		}
		
		//Initialize HTTP client
		httpClient = new HttpClient();
		httpClient.getHttpConnectionManager().getParams().setConnectionTimeout( 30000 );
		HostConfiguration hostConfig = httpClient.getHostConfiguration();
		
		if ( proxyHost == null ) {
			proxyHost = OIUtils.getProxyHost();
			proxyPort = OIUtils.getProxyPort();
		}
		
		if ( proxyHost != null && proxyPort != null && proxyPort > 0 )
			hostConfig.setProxy( proxyHost, proxyPort );

		// Create headers we can reuse for GET/POST requests
		//headers = new Header[1];
		//headers[0] = new Header( "Content-Type", "application/json" );
		headers.add( new Header( "Content-Type", "application/json" ) );
	
		setTestURI();
	}
	
	// Subclasses should override this method
    protected void setTestURI() {}
    
    public void setTestUri( String uri ) {
    	testURI = uri;
    }
    
	protected void addHeaders() {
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

	public void setHeader( String attr, String value ) {
		Iterator<Header> iter = headers.iterator();
		while ( iter.hasNext() ) {
			Header h = iter.next();
			if ( h.getName().equals( attr )) { 
				iter.remove();
				break;
			}
		}
		addHeader( attr, value );
	}
	
	public List<Header> getHeaders() {
		return headers;
	}
	
	public boolean callAPI( String addURI, String queryBody ) {
		return callAPI( addURI, queryBody, false );
	}
	
	public boolean callApiXml( String addURI, String queryBody ) {
		return callAPI( addURI, queryBody, null, false, true );
	}
	
	public void setContentType( String contentType ) {
		setHeader( "Content-Type", contentType );
	}
	
	public boolean callAPI( String addURI, String queryBody, boolean isPut ) {
		return callAPI( addURI, queryBody, null, isPut, false );
	}
	
	public boolean callAPI( String addURI, String queryBody, Map<String,String> headerMap, boolean isPut, boolean isXml ) {
		boolean retval = false;
		
		String fullURI = baseURI + addURI;
	
		EntityEnclosingMethod request;
		if ( isPut )
			request = new PutMethod( fullURI );
		else
			request = new PostMethod( fullURI );

		try {
			logger.trace( "Query body entity type set to: " + ( isXml ? "application/xml" : "application/json" ));
			StringRequestEntity entity = new StringRequestEntity( queryBody, ( isXml ? "application/xml" : "application/json" ), "UTF-8" );
			request.setRequestEntity( entity );
			
			logger.debug( "Executing " + ( isPut ? "PUT" : "POST" ) + "request to " + fullURI );
			logger.trace( "Query Body = " + queryBody );
			
			List<Header> otherHeaders = new ArrayList<Header>();
			if ( headerMap != null )
				for ( Map.Entry<String,String> entry : headerMap.entrySet() )
					otherHeaders.add( new Header( entry.getKey(), entry.getValue() ));
			
			retval = executeRequest( request, otherHeaders );
		}
		catch ( UnsupportedEncodingException ex ) {
			logger.error( ex );
		}
		
		return retval;
	}
	
	public boolean executeGet( String addURI, NameValuePair[] queryParms ) {
		String fullURI = baseURI + addURI;;
		
		GetMethod get = new GetMethod( fullURI );
		if ( queryParms != null ) {
			get.setQueryString( queryParms );
			logger.debug( "Query string = " + get.getQueryString() );
		}

		logger.debug( "Executing GET request " + fullURI );

		return executeRequest( get, null );
				
	}
	
	public JsonNode executeGetJson( String addURI, NameValuePair[] queryParms ) {
		return executeGetJson( addURI, queryParms, false );
	}
	
	public JsonNode executeGetJson( String addURI, NameValuePair[] queryParms, boolean isFullUrl ) {
		JsonNode responseJson = null;
		
		String fullURI;
		if ( isFullUrl )
			fullURI = addURI;
		else
		    fullURI = baseURI + addURI;;
		
		GetMethod request = new GetMethod( fullURI );
		if ( queryParms != null )
			request.setQueryString( queryParms );;

		logger.debug( "Executing GET request " + fullURI );
		if ( logger.isTraceEnabled() ) 
			logger.trace( "Query string: " + request.getQueryString() );

		try {
			logger.trace( "Size of headers: " + headers.size() );
			for ( Header h : headers ) {
				request.setRequestHeader( h );
				if ( logger.isTraceEnabled() )
					logger.trace( h.toString() );
			}

			InputStream instr = null;
			
			try {
				synchronized (httpClient) {
					lastStatus = httpClient.executeMethod( request );
					
					instr = request.getResponseBodyAsStream();
					if ( lastStatus >= 200 && lastStatus < 300 ) {
						logger.debug( "Successfully executed REST request, status = " + lastStatus );

						ObjectMapper mapper = new ObjectMapper();
						responseJson = mapper.readTree( instr );
						
						ObjectWriter ow = new ObjectMapper().writer().withDefaultPrettyPrinter();
						lastResponseData = ow.writeValueAsString( responseJson );
					}
					else {
						lastResponseData = readResponseIntoString( instr );
						logger.error( "Error in REST request, statusline = " + request.getStatusLine() + ", Response = " + lastResponseData );
					}
					
					if ( instr != null ) {
						instr.close();
					}		
				}
			}
			catch ( IOException ex ) {
				logger.error( "REST request failure " + ex.getMessage(), ex );
				
			}
			finally {
				if ( request != null )
					request.releaseConnection();
			}
		}
		catch ( Exception ex ) {
			logger.error( "Unknown error", ex );
		}
		
		return responseJson;
	}
	
	protected boolean executeRequest( HttpMethodBase request, List<Header> otherHeaders ) {
		boolean retval = false;
		
		try { 			
			for ( Header h : headers )
				request.setRequestHeader( h );
			if ( otherHeaders != null )
				for ( Header h : otherHeaders )
					request.setRequestHeader( h );

			StringBuffer sb = new StringBuffer();
			for ( Header h : request.getRequestHeaders() )
				sb.append( h.toString() + "," );
			logger.debug( "Headers: " + sb.toString() );
			
			InputStream instr = null;
			
			try {
				synchronized (httpClient) {
					lastStatus = httpClient.executeMethod( request );
					
					instr = request.getResponseBodyAsStream();
					if ( lastStatus >= 200 && lastStatus < 300 ) {
						logger.debug( "Successfully executed REST request, status = " + lastStatus );
						retval = true;
					}
					else {
						logger.error( "Error in REST request, statusline = " + request.getStatusLine() );
					}

					lastResponseData = readResponseIntoString( instr );

					logger.debug( "Size of result body = " + lastResponseData.length() );
					if ( lastStatus >= 400 )
						logger.debug( getResponse() );

					if ( instr != null ) {
						instr.close();
					}		
				}
			}
			catch ( IOException ex ) {
				logger.error( "REST request failure " + ex.getMessage(), ex );
			}
			finally {
				if ( request != null )
					request.releaseConnection();
			}
		}
		catch ( Exception ex ) {
			logger.error( "Unknown error", ex );
		}
		
		return retval;
	}

	private String readResponseIntoString( InputStream is ) throws IOException {
		BufferedReader reader = new BufferedReader( new InputStreamReader( is ) );

		StringBuilder response = new StringBuilder();
		
		String line;
		while ( (line = reader.readLine()) != null ) {
			response.append( line );
		}
		
		return response.toString();
	}
	
	
	public String getResponse() {
		return lastResponseData;
	}
	
	public ObjectNode getResponseAsJson() {
		JsonNode jsonResult = null;
		
		if ( lastResponseData != null ) {
			String strResult = getResponse();
			
			ObjectMapper mapper = new ObjectMapper();
			logger.debug( "Size of response body = " + lastResponseData.length());

			try { 
				jsonResult = mapper.readTree( strResult.getBytes() );
				logger.trace( strResult );		
			}
			catch ( IOException ex ) {
				logger.error( "Error converting result to JSON", ex );
				if ( strResult != null & strResult.length() < 100000 )
					logger.error( "String result : " +strResult );
				else
					logger.error( "Result > 100K - not looging" );
			}
		}

		return (ObjectNode) jsonResult;
	}	
		
	public int getRespStatus() {
		return lastStatus;
	}
}
