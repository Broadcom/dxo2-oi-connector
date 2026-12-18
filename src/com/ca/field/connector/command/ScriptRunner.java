package com.ca.field.connector.command;

import java.util.concurrent.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.*;

import org.apache.log4j.Logger;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

public class ScriptRunner implements Runnable {

	Logger logger = Logger.getLogger( getClass() );
	
	ScriptRunnerPool comPool;
	BlockingQueue<JsonNode> reqPayloads = new LinkedBlockingQueue<JsonNode>(100);

	public ScriptRunner( int poolSize ) {
		comPool = new ScriptRunnerPool( poolSize );
	
	}

	public void run() {
		while (true) {
			try {
				logger.debug( "Checking for requests, size of queue = " + queueSize() );
				JsonNode node = reqPayloads.take();
				logger.debug( "Processing request from queue" );
				process( node );
			}
			catch (InterruptedException ex ) {
				logger.warn( "Thread interrupted");
				Thread.currentThread().interrupt();
			}
		}
		
	}
	
	int queueSize() {
		return reqPayloads.size();
	}
	
	int submit( JsonNode payload, StringBuilder resp ) {
		int respCode = 200;
		
		// Validate required fields in payload
		if ( payload.get( "script" ) == null ) 
			resp.append( "Missing 'script' attribute, " );
		if ( payload.get( "parameters" ) == null )
			resp.append( "Missing 'paramaters' attribute" );
		if ( resp.toString().contains( "Missing" )) 
			respCode = 405;
		else {
			logger.info( "Submitting script " + payload.get( "script" ).asText() );
			if ( !reqPayloads.offer( payload ) ) {
				respCode = 429;
				resp.append( "Script task queue is full - try again later" );
			}
		}
		
		return respCode;
	}

	void process( JsonNode payload ) {
		String scriptName = payload.get( "script" ).asText();
		String scriptPath = ".";
		if ( payload.get( "scriptpath" ) != null )
			scriptPath = payload.get( "scriptpath" ).asText();
		
		/*
		String parmStr = payload.get( "parameters" ).asText();
		List<String> parmsList = Arrays.asList( parmStr.split( " " ) );
		*/
		
		List<String> parmsList = new ArrayList<String>();
		try {
			ArrayNode parmsArr = (ArrayNode) payload.get( "parameters" );
			for ( JsonNode node : parmsArr )
				parmsList.add( node.asText() );
		
			ScriptTask task = new ScriptTask( scriptName, scriptPath, parmsList );
			if ( comPool.submit( task ) ) 
				logger.info( "Script " + scriptName + " job submitted" );
			else
				logger.error( "Unable to submit script job " + scriptName + ", parms = " + parmsList.toString() );
		}
		catch ( Exception ex ) {
			logger.error( "ScriptRunner.process: Error in paramater list: " + ex.getMessage() );
		}
		
	}
	
	
	class ScriptTask implements Callable<Integer> {
		private String scriptName, scriptPath;
		private List<String> passedParams;
		
		ScriptTask( String _scriptName, String _scriptPath, List<String> _params ) {
			scriptName = _scriptName;
			scriptPath = _scriptPath;
			passedParams = _params;
		}
		
		public Integer call() throws Exception {
			List<String> allParams = new ArrayList<String>();
			
			allParams.addAll( Arrays.asList(new String[] { "powershell", "-ExecutionPolicy", "Bypass", "-File" } ) );
			
			String fullScriptPath = scriptPath + "\\" + scriptName;
			allParams.add( fullScriptPath );

			for ( String parm : passedParams ) {
				allParams.add( "\"" + parm + "\"" );
			}
			
			ProcessBuilder processBuilder = new ProcessBuilder( allParams );
			logger.debug( "Executing script " + processBuilder.command() );
			Process process = processBuilder.start();
			
			if ( logger.isTraceEnabled() ) {
				StringBuilder output = new StringBuilder();
		        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
		            String line;
		            while ((line = reader.readLine()) != null) {
		                output.append(line).append("\n");
		            }
		        }
				logger.trace( "Script output: \n" + output.toString() );
			}
				
			int exitCode = process.waitFor();
			
			logger.info( "Script returned: " + exitCode + "\n" );
			
			return exitCode;
		}
	}
	
}
