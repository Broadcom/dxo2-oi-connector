package com.ca.field.connector;

import java.nio.file.*;
import java.io.*;

import org.apache.log4j.*;

public class ConfigWatcher implements Runnable {

	String configPath, configFileName;
	WatchService watchService = null;
	Path configDir;
	volatile boolean isRunning;

	static Logger logger = Logger.getLogger( ConfigWatcher.class );
	
	public ConfigWatcher( String path, String filename ) {
		configPath = path;
		configFileName = filename;
	}

	@Override
	public void run() {
		isRunning = true;
		while ( isRunning ) {
			try { 
			    WatchKey key = watchService.take();
			    for (WatchEvent<?> event : key.pollEvents()) {
			        Path changed = (Path) event.context();
			        logger.debug( "File change event: " + changed );
			        if (changed.endsWith( configFileName )) {
			        	logger.info( "Reloading configuration" );
			            reloadConfiguration();
			        }
			    }
			    key.reset();
			}
			catch ( InterruptedException ex ) {
				logger.info( "Interrupt received - shutting down" );
				isRunning = false;
			}
		}
	}
	
	public boolean initialize() {
		boolean retval = false;
		logger.info( "Inititializing config file watcher with " + configPath + " and " + configFileName );

		try {
			watchService = FileSystems.getDefault().newWatchService();
			configDir = Paths.get( configPath );
			configDir.register(watchService, StandardWatchEventKinds.ENTRY_MODIFY);
			
			retval = true;
		}
		catch ( IOException ex ) {
			logger.error( "Error initializing config file watcher: " + ex.getMessage(), ex );
		}
		
		return retval;
	}
	
	private void reloadConfiguration() {
		if ( ConnectorAccelerator.getInstance().loadConfig( configFileName, false ) == null )
			logger.error( "Error updating connector configuration" );
	}

}
