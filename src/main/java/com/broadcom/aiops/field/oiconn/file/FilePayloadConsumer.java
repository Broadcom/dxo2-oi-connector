package com.broadcom.aiops.field.oiconn.file;

import java.util.*;
import java.util.regex.*;
import java.util.concurrent.*;
import java.io.*;

import org.slf4j.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.data.DataCategory;

public class FilePayloadConsumer extends FileConsumer {
	static Logger logger = LoggerFactory.getLogger( FilePayloadConsumer.class );
	
	ObjectMapper mapper = new ObjectMapper();
	JsonNodeFactory nf = JsonNodeFactory.instance;
	
	BlockingQueue<JsonNode> processQueue;

	protected File payloadFile;
	protected int maxRecords, loopDelay;
	protected String outputFileName, matchExpr, breakExpr, filterAttr, filterVal, inFormat;
	protected boolean prettyFile, isMultiLine, hasFilter = false;
	protected ArrayNode inPayloads;
	protected ArrayNode outPayloads = nf.arrayNode();
	protected Iterator<JsonNode> inputIter;
	protected String[] truncateFields = null;
	protected List<String> filterVals;
	protected Pattern matchPattern, breakPattern;
	protected DataSourceConfig dsConfig;

	// Class globals sharing state bwteen methods
	protected int totalCnt = 0, errCnt = 0, filterCnt = 0, postCnt = 0;
	protected String line;
	protected int lineCnt;
	
	public FilePayloadConsumer( ConsumerConfig cfg, BlockingQueue<JsonNode> outQ ) {
		super( cfg );
		processQueue = outQ;
	}
	
	public FilePayloadConsumer( JsonObject settings, BlockingQueue<JsonNode> outQ ) throws FileNotFoundException {
		super( null );
		settingsObj = settings;
		processQueue = outQ;
	}
	
	public boolean initialize() {
		boolean retval = false;

		if ( !resolveInputFile() )
			return false;
		payloadFile = inputFile;
		
		outputFileName = settingsObj.get( "outputfile" ); 
		prettyFile = ( outputFileName != null );
		logger.info( "Output file = " + outputFileName );
		dsConfig = config.getCollectorConfig();

		maxRecords = settingsObj.getAsInt( "maxrecs", Integer.MAX_VALUE );
		loopDelay = settingsObj.getAsInt( "delay", 0 );
		
		filterAttr = settingsObj.get( "filterattr" );
		if ( filterAttr !=  null ) {
			filterVals = settingsObj.getAsList( "filtervals" );
			hasFilter = true;
			logger.info( "Filter attr = " + filterAttr +", vals = " + filterVals.toString());
		}

		String truncStr = settingsObj.get( "truncate" ); 
		if ( truncStr != null )
			truncateFields = truncStr.split( "," );
		
		isMultiLine = settingsObj.getAsBool( "multiline", true );
		
		matchExpr = settingsObj.get( "matchexpr", ".*?(\\{.*)" );
		breakExpr = settingsObj.get( "breakexpr", "^$" );
		
		matchPattern = Pattern.compile( matchExpr );
		breakPattern = Pattern.compile( breakExpr );

		logger.info( "Match pattern = " + matchExpr );
		if ( isMultiLine ) {
			logger.info( "Break pattern = " + breakExpr );
		}
		
		inFormat = settingsObj.get( "informat", "log" );
		logger.debug( "Input format = " + inFormat);
		
		retval = extraInit();
		
		return retval;
	}
	
	@Override
	public void run() {
		
		if ( !initialize() )
			return;
		
		BufferedReader reader = null;
		JsonObject jsonObj;
		boolean isRunning = true;
		try {
			logger.info( "Reading file " + payloadFile.getCanonicalPath());
			reader = new BufferedReader( new FileReader( payloadFile ));
			lineCnt = 0;
			logger.info( "FilePayload consumer started - max records = " + maxRecords );

			// Support both JSON or log input
			if ( "json".equals( inFormat )) { 
				inPayloads = (ArrayNode) mapper.readTree(reader );
				inputIter = inPayloads.iterator();
			}
			else
				line = reader.readLine();
			
			while ( isRunning && postCnt < maxRecords ) {
				JsonNode payload = getNextPayload( reader );

				if ( payload == null ) {
					logger.debug( "No more matching payloads found. " + lineCnt + " lines processed. Exiting");
					isRunning = false;
					continue;
				}
				
				if ( payload != null ) {
					jsonObj = new JsonObject( (ObjectNode) payload );

					// Check filter if needed
					if ( hasFilter ) {
						String payloadVal = jsonObj.get( filterAttr );
						logger.debug( "Checking filter match against payload value " + payloadVal );
						boolean matchFilter = false;
						if ( payloadVal != null ) {
							for ( String value : filterVals )
								if ( value.equals( payloadVal )) {
									matchFilter = true;
									break;
								}
						}
						if ( !matchFilter ) {
							++filterCnt;
							logger.debug( "Filtering out, " + filterAttr + " does not match filter" );
							payload = null;
							continue;
						}
					}
					
					// Truncate fields
					if ( truncateFields != null ) 
						for ( String fieldRef : truncateFields ) {
							String fieldVal = jsonObj.get( fieldRef );
							if ( fieldVal != null ) {
								logger.trace( "Truncating " + fieldRef );
								jsonObj.updateField( fieldRef, fieldVal.substring( 0, 100 ));
							}
						}
					
					++postCnt;
					logger.trace( "Adding raw payload to queue" );
					try { 
						processQueue.put( payload );
						logger.trace( "Added " + payload.toString() );
					}
					catch ( InterruptedException ex ) {
						Thread.currentThread().interrupt();
						isRunning = false;
					}
					if ( prettyFile ) 
						outPayloads.add( payload );
					
					logger.debug( "Payload processed" ); 

				}
				
				if ( loopDelay > 0 ) 
					try {
						logger.trace( "Waiting " + loopDelay + " seconds" );
						Thread.sleep( loopDelay * 1000 );
					}
					catch ( InterruptedException ex ) {
						Thread.currentThread().interrupt();
						isRunning = false;
					}
			}
		}
		catch ( IOException ex ) {
			logger.error( "Error reading payload file", ex );
			return;
		}
		catch ( InvalidConfigurationException ex2 ) {
			logger.error( "Error parsing payload file", ex2);
			return;
		}
		finally {
			if ( reader != null )
				try {
					reader.close();
				}
				catch ( IOException ex ) {
					logger.error( "Error closing reader" );
			}
		}

		logger.info( "Total payloads = " + totalCnt + ", filtered out = " + filterCnt + ", parsing errors = " + errCnt + ", total sent = " + postCnt );
		
		// Write to outputFile if desired
		/*
		if ( prettyFile && outPayloads.size() > 0 ) 
			logger.info( "Writing output to file " + outputFileName );
			try {
				Utils.writeJson(outPayloads, outputFileName, null);
			}
			catch ( Exception ex ) {
				logger.error( "Error writing to output file: " + ex.getMessage() );
			}
		*/

		// Poll topology after some delay
		try {
			Thread.sleep( 5000 );
		}
		catch ( InterruptedException ex ) {
			Thread.currentThread().interrupt();
		}
		
		if ( config.isEnabled( DataCategory.TOPOLOGY ) ) {
			logger.info( "Generating topology" );
			pollTopology();
		}
		else
			logger.info( "Topology not enabled" );

	}

	protected JsonNode getNextPayload( BufferedReader reader ) throws IOException, InvalidConfigurationException {
		JsonNode payload = null;
		ObjectNode parseObj;
		
		boolean lineMatch;
		String firstLine = null;

		// For json, just get next entry in array
		if ( "json".equals( inFormat )) {
			if ( inputIter.hasNext() )
				payload = inputIter.next();
			return payload;
		}
		
		// For log type we parse and look for a match
		while ( payload == null && line != null ) {
			logger.debug( "Current line cnt = " + lineCnt );
			StringBuilder sb = new StringBuilder();
			
			while ( line!= null && line.isEmpty() ) {
				++lineCnt;
				line = reader.readLine();
			}
			
			lineMatch = false;
			// Find a line that matches the "first line" matching expression
			while ( !lineMatch && line != null ) {
				++lineCnt;
				lineMatch = checkLineMatch( sb, line);
				if ( lineMatch )
					firstLine = line;
				else
					line = reader.readLine();
			}
			
			if ( !lineMatch )
				return null;
			
			logger.debug( "Match found at line " + lineCnt );
			parseObj = nf.objectNode();
			
			// For multi-line loop process with seprate method that can be overriden
			if ( isMultiLine ) 
				processMultiLine( reader, sb, parseObj );
			
			// Truncate extra characters past the last }
			int endPos = sb.lastIndexOf ("}");
			if ( endPos == -1 ) {
				logger.debug( "Not well formatted json" );
				++errCnt;
				continue;
			}
			else 
				sb.setLength( endPos + 1 );
			
			// We should have a valid JSON string, try to parse it
			try {
				payload = parsePayload( sb.toString(), firstLine, parseObj );
				++totalCnt;
			}
			catch ( Exception ex ) {
				logger.debug( "Failed to parse json: " + sb.substring( 0, 30 ) + "..." );
				++errCnt;
				payload = null;
			}

		}
		
		return payload;
	}
	
	protected void processMultiLine( BufferedReader reader, StringBuilder sb, ObjectNode parseObj ) throws IOException {
		line = reader.readLine();
		while ( line != null ) {
			++lineCnt;
			sb.append( line );
			Matcher m = breakPattern.matcher( line );
			if ( m.matches() ) {
				logger.debug( "End of multi-line payload at line " + lineCnt );
				break;
			}
			line = reader.readLine();
		}
	}
	
	protected JsonNode parsePayload( String rawData, String firstLine, ObjectNode parseObj ) throws IOException {
		return  mapper.readTree( rawData );
	}

	
	private boolean checkLineMatch( StringBuilder sb, String line ) {
		Matcher m = matchPattern.matcher( line );
		
		if ( !m.matches() )
			return false;
		
		// Single liine processing
		String jsonStr = m.group(1);
		if ( !isMultiLine ) {
			int endPos = jsonStr.lastIndexOf( '}' );
			if ( endPos != -1 ) 
				sb.append(jsonStr.substring( 0, endPos+1 ));
			else
				return false;
		}
		else
			sb.append( jsonStr );
		
		return true;
	}

}
