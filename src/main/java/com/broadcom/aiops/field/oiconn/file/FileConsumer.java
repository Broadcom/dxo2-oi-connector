package com.broadcom.aiops.field.oiconn.file;

import java.io.File;

import org.slf4j.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.AConsumer;
import com.broadcom.aiops.field.oiconn.config.ConsumerConfig;
import com.broadcom.aiops.field.oiconn.config.DataCategoryPollConfig;
import com.broadcom.aiops.field.oiconn.data.DataCategory;

/**
 * Base class for all file-based consumers.
 *
 * Provides a common input-file resolution strategy: the ./data/ directory is
 * tried first (the preferred convention for placing input files), and the
 * configured path is used as-is if the file is not found there.  This means:
 *
 *   inputfile: f5export.csv        -> resolves to ./data/f5export.csv
 *   inputfile: /abs/path/file.csv  -> absolute path used directly
 *   inputfile: other/file.csv      -> tried as ./data/other/file.csv first,
 *                                     then ./other/file.csv
 *
 * Also provides a default periodic polling loop, mirroring RESTConsumer's
 * inventory scheduling: initialize() runs once, then pollInventory() is
 * called on the interval configured via datacategories.inventory
 * (pollinterval_secs|mins), followed by pollTopology() when the topology
 * category is enabled. Subclasses that need a different run loop (e.g.
 * FilePayloadConsumer's log-tailing model) may override run() instead.
 */
public abstract class FileConsumer extends AConsumer {

	static Logger logger = LoggerFactory.getLogger( FileConsumer.class );

	/** Resolved input file — set by {@link #resolveInputFile()}. */
	protected File inputFile;

	protected volatile boolean isRunning;

	public FileConsumer( ConsumerConfig cfg ) {
		super( cfg );
	}

	/**
	 * Resolves the {@code inputfile} setting to a {@link File}.
	 * Tries {@code ./data/<inputfile>} first; falls back to the value as
	 * configured (handles absolute paths and explicit relative paths).
	 *
	 * Sets {@link #inputFile} and returns {@code true} on success.
	 * Logs an error and returns {@code false} if the file cannot be found.
	 */
	protected boolean resolveInputFile() {
		String inputFileName = getSettings().get( "inputfile" );
		if ( inputFileName == null ) {
			logger.error( "'inputfile' setting is required" );
			return false;
		}

		// Preferred location: ./data/<configured-name>
		File f = new File( "data", inputFileName );
		if ( !f.exists() ) {
			// Fall back to path as configured (covers absolute paths)
			f = new File( inputFileName );
		}

		if ( !f.exists() ) {
			logger.error( "Input file not found: " + inputFileName
					+ " (tried ./data/" + inputFileName + " and path as given)" );
			return false;
		}

		inputFile = f;
		logger.debug( "Resolved input file: " + f.getPath() );
		return true;
	}

	/**
	 * Performs one poll cycle's worth of collection + row processing.
	 * No-op by default; subclasses that rely on the default {@link #run()}
	 * loop below override this instead of run() itself.
	 */
	protected void pollInventory() {
	}

	@Override
	public void run() {
		logger.info( "Initializing Consumer " + config.getId() );

		if ( !initialize() ) {
			logger.error( "Error during initialization - terminating consumer" );
			return;
		}

		if ( config.isConfigOnly() ) {
			logger.info( config.getId() + " - configonly mode - terminating" );
			return;
		}

		DataCategoryPollConfig pollCfg = config.getPollConfig( DataCategory.INVENTORY );
		if ( pollCfg == null ) {
			logger.error( "Inventory poll config not found - stopping consumer" );
			return;
		}

		long invPollIntervalSecs = pollCfg.isEnabled() ? pollCfg.getPollIntervalSecs() : 3600;
		logger.info( "Inventory polling interval " + invPollIntervalSecs + " seconds" );

		boolean doTopology = config.isEnabled( DataCategory.TOPOLOGY );

		isRunning = true;
		while ( isRunning ) {
			long startTime = System.currentTimeMillis();

			try {
				logger.info( "Polling inventory" );
				pollInventory();
				logger.info( "Inventory poll complete" );

				if ( doTopology ) {
					// Brief delay to let the downstream pipeline populate TAS vertices
					// before topology relationships are built from them.
					Thread.sleep( 5000 );
					logger.info( "Generating topology" );
					pollTopology();
				}
			}
			catch ( InterruptedException ex ) {
				isRunning = false;
				logger.info( "Interrupt received - stopping consumer" );
				continue;
			}
			catch ( Exception ex ) {
				logger.error( "Unchecked exception during poll cycle: " + ex.getMessage(), ex );
			}

			long nextPoll = startTime + invPollIntervalSecs * 1000;
			long delay = nextPoll - System.currentTimeMillis();

			if ( delay > 0 ) {
				logger.info( "Waiting for next poll cycle" );
				logger.debug( "Delay = " + delay / 1000 + " secs" );

				try {
					Thread.sleep( delay );
				}
				catch ( InterruptedException ex ) {
					isRunning = false;
					logger.info( "Interrupt received - stopping consumer" );
				}
			}
		}
	}

	/**
	 * Returns the consumer settings.  Uses {@code settingsObj} so that
	 * subclasses that accept a raw {@link JsonObject} in their constructor
	 * (rather than a {@link ConsumerConfig}) also work correctly.
	 */
	@Override
	public JsonObject getSettings() {
		return settingsObj;
	}
}
