package com.broadcom.aiops.field.oiconn.file;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.data.*;
import com.broadcom.aiops.field.oiconn.normalize.NormalizeConfig;
import com.broadcom.aiops.field.utils.*;

/**
 * File-type consumer that reads a CSV file and treats each row as a flat set
 * of name/value pairs — the file-based analogue of a REST collector's result
 * set.  {@link #collectRows()} is the "collection" step (parallel to
 * RESTConsumer's collectFromUrl/getResultArr); the default
 * {@link #pollInventory()} is the generic "row processing" step for the
 * common case of one CSV row mapping to one inventory item of a single
 * configured mdrtype.
 *
 * Subclasses with more complex row transforms (e.g. one row contributing to
 * several different object types, as in F5ConfigFileConsumer) override
 * pollInventory() and reuse only collectRows() for collection.
 */
public class CSVFileConsumer extends FileConsumer {

	static Logger logger = LoggerFactory.getLogger( CSVFileConsumer.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;

	protected DataSourceConfig dsConfig;
	protected NormalizeConfig normCfg;
	protected InvFilterSet filterSet;
	protected int maxRecs;

	public CSVFileConsumer( ConsumerConfig cfg, BlockingQueue<PolledPayload> outQ ) {
		super( cfg );
		processQ = outQ;
	}

	@Override
	public boolean initialize() {
		if ( !resolveInputFile() )
			return false;

		dsConfig = config.getCollectorConfig();

		MdrDataProcessorConfig dpCfg = dsConfig.getDPConfigForType( DataCategory.INVENTORY );
		if ( dpCfg == null ) {
			logger.error( "No inventory processor config found - check data-source YAML" );
			return false;
		}

		normCfg = dpCfg.getNormalizer();

		DataCategoryPollConfig invPollCfg = config.getPollConfig( DataCategory.INVENTORY );
		filterSet = ( invPollCfg != null ) ? invPollCfg.getFilterSet() : null;

		maxRecs = Utils.parseInt( config.getSetting( "maxrecs" ), Integer.MAX_VALUE );

		logger.info( getClass().getSimpleName() + " initialized: file=" + inputFile.getPath() );
		return true;
	}

	/**
	 * Reads the resolved input file fresh and returns its rows as a canonical
	 * array of name/value objects — the file-based "collection" step. Rows that
	 * don't pass the configured inclfilter/exclfilter/reqattrs are dropped here,
	 * before any row is turned into an inventory item.
	 */
	protected ArrayNode collectRows() {
		ArrayNode rows = nf.arrayNode();
		int filterCnt = 0;

		try ( CsvReader reader = new CsvReader( inputFile ) ) {
			logger.info( "Reading CSV file: " + inputFile.getCanonicalPath() );

			ObjectNode row;
			while ( ( row = reader.readNextAsJson() ) != null ) {
				if ( filterSet != null && !filterSet.isIncluded( new JsonObject( row ) ) ) {
					++filterCnt;
					continue;
				}

				if ( rows.size() >= maxRecs ) {
					logger.warn( "Stopping at maxRecs = " + maxRecs );
					break;
				}

				rows.add( row );
			}
		}
		catch ( IOException ex ) {
			logger.error( "Error reading CSV file", ex );
		}

		if ( filterCnt > 0 )
			logger.info( filterCnt + " row(s) filtered out" );

		return rows;
	}

	@Override
	protected void pollInventory() {
		String mdrType = dsConfig.getSettings().get( "mdrtype" );
		if ( mdrType == null ) {
			logger.error( "'mdrtype' setting is required in the data-source config settings block" );
			return;
		}

		ArrayNode rows = collectRows();

		toNormalizer = new HashSet<String>();
		int totalCnt = 0, errCnt = 0;

		for ( JsonNode row : rows ) {
			++totalCnt;
			try {
				PolledInvItem item = invRepo.addItem( mdrType, row );
				toNormalizer.add( item.getKey() );
				logger.debug( "Queued item: " + item.getName() );
			}
			catch ( InvalidDataException ex ) {
				++errCnt;
				logger.error( "Unable to create inventory item from row " + totalCnt + ": " + ex.getMessage() );
			}
		}

		logger.info( "CSV processing complete: " + totalCnt + " rows read, " + errCnt + " errors" );

		sendToNormalizer( mdrType, normCfg );
	}

}
