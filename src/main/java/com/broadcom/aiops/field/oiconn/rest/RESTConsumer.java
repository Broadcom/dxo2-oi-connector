package com.broadcom.aiops.field.oiconn.rest;

import java.util.*;
import java.util.regex.*;
import java.util.concurrent.*;
import java.io.StringReader;
import java.net.URLEncoder;

import org.apache.logging.log4j.ThreadContext;
import org.slf4j.*;
import org.jdom2.*;
import org.jdom2.input.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.*;
import com.broadcom.aiops.field.oiconn.data.*;
import com.broadcom.aiops.field.oiconn.data.nass.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.normalize.*;
import com.broadcom.aiops.field.oiconn.rest.pagination.*;
import com.broadcom.aiops.field.utils.*;


public class RESTConsumer extends AConsumer  {

	static Logger logger = LoggerFactory.getLogger( RESTConsumer.class );
	
	protected JsonNodeFactory nf = JsonNodeFactory.instance;
	protected ObjectMapper mapper = new ObjectMapper();
	protected SAXBuilder builder = new SAXBuilder();
	
	protected Thread metricPollerThread;
	
	//protected JsonNode config;
	protected String mdrName;
	protected String baseEndpoint, loginUri;
	protected Properties configProps;
	protected RestDataSourceConfig dsConfig;
	protected APaginationScheme paginationScheme;
	protected MetricPollConfigRepository metPollCfgRepo;
	protected MetricRepository metricRepo;
	
	protected RESTConnection mdrConn;
	protected IAuthenticate authenticator;

	protected Pattern urlTokenPattern = Pattern.compile( "(?<!\\\\)\\{([^}]*)(?<!\\\\)\\}" );
	protected int maxRecs, metricPollIntervalSecs, metricInvQueryBatch;
	protected long lastMetricEndTime = -1;
	protected boolean isXml = false, metricsThreadStarted = false, logMetrics = false;
	protected volatile boolean isRunning;

	public RESTConsumer( ConsumerConfig _config, BlockingQueue<PolledPayload> outQ ) {
		super( _config );
		processQ = outQ;
	}
	
	final public boolean initialize() {
		boolean retval = false;

		baseEndpoint = config.getEndpoint();
		Properties loginProps = Utils.getPropsFromJson( config.getLogin() );
		dsConfig = (RestDataSourceConfig) config.getCollectorConfig();
		paginationScheme = dsConfig.getPaginationScheme();
		// invRepo and tasRepo set in AConsumer
		String contentType = dsConfig.getSettings().get( "contentType" );
		logger.debug( "DS settings = " + dsConfig.getSettings().toStringRaw() );
		logger.debug( "contentType = " + contentType );
		if ( contentType != null && "xml".equalsIgnoreCase( contentType ))
			isXml = true;
		
		//Set Thread Context variable for payload and metric loggers
		ThreadContext.put( "consumerid", config.getId() );			
		
		if ( baseEndpoint == null || (loginProps.get( "uri" ) == null && loginProps.get( "token" ) == null )) {
			logger.error( "'endpoint' and one of 'login.uri' and 'login.token' are required" );
		}
		else {
			logger.info( "Creating connection to " + baseEndpoint );
			//TODO Make this configurable
			mdrConn = new RESTConnection( baseEndpoint, true );
			if ( isXml )
				mdrConn.setContentType( "application/json" );
			
			if ( !config.isConfigOnly() ) {  // Skip authentication if just testing config
				authenticator = AAuthenticator.getAuthenticator( loginProps );
				retval = authenticator.authenticate( mdrConn );
				logger.info( "Authenticated: " + retval );
				
				if ( retval && logger.isTraceEnabled() ) {
					StringBuilder sb = new StringBuilder();
					mdrConn.getHeaders().forEach( header -> sb.append( " " + header.toString() ) );
					logger.trace( "Headers:" + sb.toString() );
				}
			}
			else
				retval = true;
		}
		
		// Load Metric Config if enabled
		if ( retval && config.isEnabled( DataCategory.METRICS )) {
			retval = false;
			DataCategoryPollConfig pollCfg = config.getPollConfig( DataCategory.METRICS );
			JsonObject settings = pollCfg.getSettings();
			String configFileName = settings.get( "configfile" );
			if ( configFileName != null ) { 
				try {
					metPollCfgRepo = new MetricPollConfigRepository( dsConfig.getProduct() );
					metPollCfgRepo.loadMetricConfig( configFileName );
					logMetrics = settings.getAsBool( "logmetrics", false );
					metricRepo = new MetricRepository( config.getId(), true, logMetrics, settings.getAsBool( "postdata", true ));
					metricPollIntervalSecs = settings.getAsInt( "pollinterval_secs", 300 );
					metricInvQueryBatch = settings.getAsInt( "querybatch", 10 );
					
					retval = true;
				}
				catch ( Exception ex ) {
					logger.error( "Error loading metric polling config: " + ex.getMessage(), ex );
				}
			}
			else
				logger.error( "Missing 'configfile' in metrics configuration" );
		}
		
		
		if ( retval ) {
			maxRecs = Utils.parseInt( config.getSetting( "maxrecs" ), Integer.MAX_VALUE );
			try {
				retval = extraInit();
			}
			catch ( InvalidConfigurationException ex ) {
				logger.error( ex.getMessage() );
				retval = false;
			}
		}
		
		return retval;
	}

	public boolean extraInit() {
		return true;
	}

	public void run() {
		logger.info( "Initializing Consumer " + config.getId() );

		
		if ( !initialize() ) {
			logger.error( "Error during initialization - terminating consumer" );
			return;
		}

		if ( config.isConfigOnly() )  {
			logger.info( config.getId() + " - configonly mode - terminating" );
			return;
		}
		
		long nextInvPoll = System.currentTimeMillis(), nextAlertPoll = -1; 
		
		// Inventory poll config
		DataCategoryPollConfig pollCfg = config.getPollConfig( DataCategory.INVENTORY );
		if ( pollCfg == null ) { 
			logger.error( "Inventory poll config not found - stopping consumer" );
			return;
		}
		
		long invPollIntervalSecs = 3600;  // Default
		
		if ( pollCfg.isEnabled() ) {
			invPollIntervalSecs = pollCfg.getPollIntervalSecs();
			logger.info( "Inventory polling interval " + invPollIntervalSecs + " seconds" );
		}
		else
			logger.info( "Inventory Polling not enabled" );
		
		long alertPollIntervalSecs = 300;  // Default

		// Alerts poll config
		boolean doPollAlerts = false;
		pollCfg = config.getPollConfig( DataCategory.ALERTS );
		if ( pollCfg != null && pollCfg.isEnabled() ) {
			doPollAlerts = true;
			alertPollIntervalSecs = pollCfg.getPollIntervalSecs();
			logger.info( "Alert polling interval " + alertPollIntervalSecs + " seconds" );
			nextAlertPoll = System.currentTimeMillis();
		}
		
		
		// Make sure we have something to poll
		if ( config.isEnabled( DataCategory.INVENTORY ) || config.isEnabled( DataCategory.ALERTS ) )
			isRunning = true;
		while ( isRunning ) {
			// Poll Inventory 
			long startTime = System.currentTimeMillis();
			logger.info( "Polling inventory" );
			if ( startTime >= nextInvPoll ) {
				try {
					pollInventory();
					logger.info( "Inventory poll complete" );
					
					// Register metrics if needed
					if ( config.isEnabled( DataCategory.METRICS ) )
						createAndRegisterMetrics();
				}
				catch ( Exception ex ) {
					logger.error( "Unchecked exception polling inventory: " + ex.getMessage(), ex );
				}
				
				nextInvPoll = Math.max( System.currentTimeMillis(), startTime + invPollIntervalSecs * 1000 );
			} 
			long nextPoll = nextInvPoll;
			
			// Start Metric Polling Thread if needed
			if ( config.isEnabled( DataCategory.METRICS ) && metricPollerThread == null ) {
				metricPollerThread = new Thread( new MetricPoller(), config.getId() + "-MetricPoller" );
				
				// Delay a few seconds to make sure TAS repo is populated
				try {
					Thread.sleep( 5000 );
				}
				catch ( InterruptedException ex ) {
					isRunning = false;
					continue;
				}
				
				// Start 
				logger.info( "Starting Metric Poller Thread for " + config.getId() );
				metricPollerThread.start();
			}
			
			// Alert polling if needed
			if ( doPollAlerts ) {
				startTime = System.currentTimeMillis();
				if ( startTime >= nextAlertPoll ) {
					logger.info( "Polling Alerts" );
					try {
						pollAlerts();;
						logger.info( "Alert poll complete" );
					}
					catch ( Exception ex ) {
						logger.error( "Unchecked exception polling alerts: " + ex.getMessage(), ex );
					}
					
					nextAlertPoll = Math.max( System.currentTimeMillis(), startTime + alertPollIntervalSecs * 1000 );
					
					if ( nextAlertPoll < nextPoll )
						nextPoll = nextAlertPoll;
				}
			}
			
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
		} // while
		
		// Clean up - shut down metric poller thread if needed
		if ( metricPollerThread != null ) {
			metricPollerThread.interrupt();
			logger.info( "Waiting for metric poller to exit" );
			try {
				metricPollerThread.join();
			}
			catch ( InterruptedException ex ) {
				Thread.currentThread().interrupt();
			}
		}

	}

	protected void pollInventory() {
		MdrDataProcessorConfig invPollConfig = dsConfig.getDPConfigForType( DataCategory.INVENTORY );
		NormalizeConfig normCfg = invPollConfig.getNormalizer();
		
		List<CollectorConfig> collectors = dsConfig.getCollectorsForCategory( DataCategory.INVENTORY );
		
		for ( CollectorConfig coll : collectors ) {
			//logger.debug( "Collector properties: " + props.toString() )
			String collId = coll.getCollId();
			String urlId = coll.getUrlId();
			String mdrType = coll.getMdrType();
			logger.debug( "Collecting data from " + collId + " for type " + mdrType );

			Iterator<Object> forEachIter = null;
			String forEachSettingAttr = coll.getForEachSettingAttr();
			ArrayNode forEachSettingArr = null;
			Object loopData;
			
			forEachIter = getForEachIter( coll, dsConfig );
			boolean singlePoll = ( forEachIter == null );

			int loopcnt = 0;
			while ( singlePoll || forEachIter.hasNext() ) {
				++loopcnt;
				if ( !singlePoll )
					loopData = forEachIter.next();
				else
					loopData = null;
				
				toNormalizer = new HashSet<String>();
				
				RestCollectorUrl url = dsConfig.getUrl( urlId );
				if ( url == null ) {
					logger.error( "Url '" + urlId + "' not found" );
					break;
				}
				
				String urlStr = url.getUrl();
				String nextPgUrlStr = url.getNextPageUrl();
				logger.trace( "Next Page url: " + nextPgUrlStr );
				
				logger.info( "Polling '" + collId + "'" );
				
				ArrayNode resultArr = null;
				
				JsonNode results = null;
				Element xmlResults = null;
				if ( isXml ) {
                   xmlResults = collectFromUrlXml( urlStr, coll.getParams(), loopData );
                   if ( xmlResults != null )
                	   resultArr = getResultArrXml( xmlResults, coll.getResultsAttr(), coll.getEntryTag() );
				}
				else {
					results = collectFromUrl( urlStr, coll.getParams(), loopData );
					if ( results != null )
						resultArr = getResultArr( results, coll.getResultsAttr() );
				}
				
				if ( resultArr == null )
					logger.warn( "No results returned from '" + urlId + "'" );
				
				int totCnt = 0, pgCnt = 0;
				while ( resultArr != null ) {
					++pgCnt;
					logger.debug( resultArr.size() + " results returned" );
					int pgRes = processInvResults( coll, resultArr, loopData, totCnt );   // False either means an error or we are past maxRecs;
					totCnt += pgRes;
					if ( pgRes < resultArr.size() || totCnt >= maxRecs )  
						break;
					
					if ( paginationScheme == null )
						break;
					
					// Check for more pages;
					resultArr = null;
					JsonNode nextPgResults = paginationScheme.getNextPageResults( this, nextPgUrlStr, results, xmlResults );
					if ( nextPgResults != null ) {
						// If xml we do all of the processing in getNextPageResults
						resultArr = getResultArr( nextPgResults, coll.getResultsAttr() );
						results = nextPgResults;
					    nextPgResults = null;	
					}
					else 
						logger.warn( "No results returned from next page" );
					
				} // while
				
				logger.info( totCnt + " total results processed, " + pgCnt + " pages" );
				
				sendToNormalizer( mdrType, normCfg );
				
				// Check if we're in a foreach loop or not
				if ( singlePoll )
					break;
				// Check maxRecs
				if ( loopcnt >= maxRecs ) {
					logger.debug( "Stopping at " + maxRecs + " records per maxRecs" );
					break;
				}
			} /* while looping */
			
		} // for collectors
		
	}
	
	protected int processInvResults( CollectorConfig coll, ArrayNode resultArr, Object loopData, int prevCnt ) {
		boolean retval = true;

		String mdrType = coll.getMdrType();
		DataCategoryPollConfig invPollCfg = config.getPollConfig( DataCategory.INVENTORY );
		InvFilterSet invFilterSet = ( invPollCfg != null ) ? invPollCfg.getFilterSet() : null;
		int invCnt = 0, errCnt = 0, filterCnt = 0, catFilterCnt = 0;
		JsonObject addFromParent = coll.getAddFromParent();
		while ( retval ) {
			for ( JsonNode node : resultArr ) {
				if ( prevCnt + invCnt > maxRecs ) {
					logger.warn( "Stopping at maxRecs = " + maxRecs );
					retval = false;
					break;
				}

				// Check if this item matches any inclusion filter
				//ObjectNode node = (ObjectNode) o;
				if ( !coll.matchFilter( node ) ) {
					++filterCnt;
					continue;
				}

				// Check the category-level inclfilter/exclfilter/reqattrs filter
				if ( invFilterSet != null && !invFilterSet.isIncluded( new JsonObject( (ObjectNode) node ) ) ) {
					++catFilterCnt;
					continue;
				}

				++invCnt;
				try {
					PolledInvItem item = invRepo.addItem( mdrType, node );
					if ( coll.getOIType() != null ) 
						item.setOIType( coll.getOIType() );

					// Add attributes from parent object into payload for use with normalization
					if ( addFromParent != null ) {
						String srcAttr, destAttr, srcValue;
						Iterator<String> iter = addFromParent.getNode().fieldNames();
						while ( iter.hasNext() ) {
							destAttr = iter.next();
							srcAttr = addFromParent.get( destAttr );
							srcValue = getFromLoopData( srcAttr, loopData );
							if ( srcValue == null ) 
								// Check added attributes of parent
								srcValue = item.getAddAttrs().get( srcAttr );

							if ( srcValue != null )
								item.addAttr( destAttr, srcValue );
							else 	
								logger.trace( "'" + srcAttr + "' not found in parent payload" );
						}
					}
					
					toNormalizer.add( item.getKey() );
				}
				catch ( InvalidDataException ex ) {
					++errCnt;
					logger.error( "Unable to parse payload and create inventory item: " + ex.getMessage() );
				}
				catch ( Exception ex2 ) {
					++errCnt;
					logger.error( "Unchecked exception creating inventory item", ex2 );
				}
			}
			
			break;
		}

		logger.info( config.getId() + ": Loaded " + invCnt + " Inventory items, " + filterCnt + " filtered out (collector filter), "
				+ catFilterCnt + " filtered out (inventory filter), " + errCnt + " errors" );
		
		return invCnt;
	}
	
	Iterator<Object> getForEachIter( CollectorConfig collCfg, DataSourceConfig dsConfig ) {
		Iterator<Object> retval = null;
		
		ObjectNode forEachObj = collCfg.getForEach().getNode();
		
		if ( forEachObj != null ) {
			if ( forEachObj.get( "mdrtype" ) != null ) {
				String mdrType = forEachObj.get( "mdrtype" ).asText();
				Collection<? extends PolledInvItem> parentData = invRepo.getAllByType( mdrType );
				retval = (Iterator<Object>) (Iterator<?>) parentData.iterator();
			}
			else if ( forEachObj.get( "pollersetting" ) != null ) {
				ArrayNode settingArr = (ArrayNode) config.getSettings().getNode().get( forEachObj.get( "pollersetting" ).asText() );
				retval = (Iterator<Object>) (Iterator<?>) settingArr.elements();
			}
		}
		
		return retval;
	}
	
	/*
	JsonObject getLoopData( Object rawdata ) {
		if ( rawdata instanceof PolledInvItem ) 
			return ((PolledInvItem) rawdata).getPayload();
		else if ( rawdata instanceof JsonNode ) 
			return new JsonObject( (ObjectNode) rawdata );
		else
			return null;
	}
	*/
	
	protected void createAndRegisterMetrics() {
		
		logger.info( "Creating and registering metrics" );
		
		List<String> metricPollTypes = config.getMetricPollTypes();
		
		// Iterate through inventory and poll config by type and get configuration
		for ( String mdrType : metricPollTypes ) {
			logger.info( "Loading metric polling config for type " + mdrType );
			
			List<MetricPollConfig> metricCfgs = metPollCfgRepo.getByType( mdrType );
			if ( metricCfgs == null || metricCfgs.size() == 0 ) {
				logger.warn( "No metric poll config found for type" );
				continue;
			}
			
			// Now iterate through all inventory of the given type and create metrics
			Collection<? extends PolledInvItem> invByType = invRepo.getAllByType( mdrType );
			int itemCnt = 0, regCnt = 0, noVertex = 0;
			logger.info( "Registering metrics for " + mdrType );
			
			List<Metric> metricsToRegister = new ArrayList<Metric>();
			for ( PolledInvItem item : invByType ) {
				++itemCnt;
				if ( item.getVertex() != null ) {
					if ( item.needsReg() ) {
						++regCnt;
						for ( MetricPollConfig cfg : metricCfgs ) {
							Metric metric = metricRepo.create( item, cfg );
							metricsToRegister.add( metric );
						}
						item.clearRegFlag();
					}
				}
				else
					++noVertex;
			}
			
			logger.info( itemCnt + " total items, " + regCnt + " need registration, " + noVertex + " missing vertex" );
			metricRepo.registerMetrics( metricsToRegister );
			logger.info( metricsToRegister.size() + " metrics registered for type " + mdrType );

		}
		
		logger.info( "Total metrics in repo " + metricRepo.getMetricCount() );
		
	}
	
	
	protected void pollAlerts() {
		// No-op if not overridden by subclass
	}
	
	ArrayNode getResultArr( JsonNode results, String resultsAttr ) {
		ArrayNode resultArr;
		if ( results != null ) {
			resultArr = (ArrayNode) results.get( resultsAttr);
			if ( resultArr == null ) {
				logger.error( "Result attribute " + resultsAttr + " not found" );
			}
		}
		else
			resultArr = null;
    
		return resultArr;
	}	
	
	ArrayNode getResultArrXml( Element results, String resultsAttr, String entryTag ) {
		// This will need to be custom and implemented in subclass - if not, return empty array
		return nf.arrayNode();
	}
	
	ArrayNode convertXmlArrToJson( List<Element> xmlResultArr, String entryTag ) {
		// Also only here for subclasses to implement - not supported by default
		return nf.arrayNode();
	}

	JsonNode collectFromUrl( String urlTempl, JsonObject extraSettings, Object loopData ) {
		String urlStr = expandUrl( urlTempl, extraSettings, loopData );
		
		JsonNode results = null;
		if ( urlStr != null ) { 
			logger.debug( "Calling Url " + urlStr );
			
			results = mdrConn.executeGetJson(urlStr, null );
		}
	
		return results;
	}
	
	Element collectFromUrlXml( String urlTempl, JsonObject extraSettings, Object loopData ) {
		String urlStr = expandUrl( urlTempl, extraSettings, loopData );

		Element results = null;

		if ( urlStr != null ) {
			logger.debug( "Calling Uri " + urlStr );
	
			boolean success = mdrConn.executeGet( urlStr, null);
			if ( success ) {
				try { 
					Document doc = builder.build( new StringReader( mdrConn.getResponse() ));
					results = doc.getRootElement();
				}
				catch ( Exception ex ) {
					logger.error( "Error parsing XML response " + ex.getMessage(), ex );
				}
			}
		}
		
		return results;
	}
	
	/**
	 * Generate the url, expanding variable references as needed. 
	 * @param urlTempl - The url template string from the MDR yaml
	 * @param extraSettings - A JsonObject generally representing parameters or settings (generally the params entry from the collect block in the connector yaml
	 * @param loopData - If we're looping through parents and calling url to get children, thsi is a reference to the parent inventory object
	 *                   It could also be reference to a yaml array from the master config object
	 * @return The expanded URL string - null if error during expansion
	 */
	public String expandUrl( String urlTempl, JsonObject extraSettings, Object loopData ) {
		Matcher matcher = urlTokenPattern.matcher( urlTempl );
		
		String result = urlTempl;
		boolean hasError = false;
		while (matcher.find()) {
			String token = matcher.group(1);
		    String replaceVal = tokenResolve( token, extraSettings, loopData );
		    
		    if ( replaceVal == null ) {
		    	hasError = true;
		    	replaceVal = "<'" + token + "' not found>";
		    }
	    	result = result.replace( "{" + token + "}", replaceVal );
		}
		
		logger.debug( "Tokenized url: " + result );
		
		if ( hasError ) {
			logger.error( "Error resolving tokens in url: " + result );
			result = null;
		}
		
		return result;
	}
	
	protected String tokenResolve( String token, JsonObject extraSettings, Object loopData ) {
		logger.trace( "Resolving token " + token );
		String result = config.getSetting( token );

		// Get value of entry (i.e. params entry)
		if ( result == null && extraSettings != null )
			result = extraSettings.get( token, null );
		
		// Check if result needs further expansion
		if ( result != null ) {
			if ( result.startsWith( "{" ) && result.endsWith( "}" ) )
				result = getFromLoopData( result.substring(1, result.length() - 1 ), loopData );
		}
		else
			logger.trace( "extraSettings = " + extraSettings.toStringRaw() );
		
		if ( result != null ) 
			try {
				result = URLEncoder.encode( result, "UTF-8" );
			}
			catch ( Exception ex ) {
				logger.warn( "Error URL encoding string '" + result + "'" );
				result = null;
			}
		
		logger.trace( "Token resolved to " + result );
		
		return result;
	}
	
	protected String getFromLoopData( String token, Object loopData ) {
		String retval = null;
		
		if ( loopData != null ) {
			if ( loopData instanceof JsonObject )
				retval = ( (JsonObject) loopData).get( token );
			else if ( loopData instanceof PolledInvItem ) {
				PolledInvItem item = ( PolledInvItem ) loopData;
				retval = item.getPayload().get( token );
				if ( retval == null )
					retval = item.getAddAttrs().get( token );
				if ( retval == null )
					logger.trace( "'" + token + "' not found in loopdata" );
			}
			else
				logger.warn( "Unrecognized object type for loop data " + loopData.getClass().getName() );
		}
		else
			logger.debug( "loopData is null" );
		
		return retval;
	}
	
	/*
	protected String getFromLoopData( String token, JsonObject loopData ) {
		String retval = null;
		
		logger.trace( "Resolving " + token + " from loop data" );
		if ( loopData != null ) { 
			retval = loopData.get( token );
			if ( retval == null && logger.isTraceEnabled() ) 
				logger.trace( "loopdata = " + loopData.toStringRaw() );
		}
		else
			logger.debug( "loopData is null" );
		
		return retval;
	}
    */
	
	public RESTConnection getConnection() {
		return mdrConn;
	}
	
	public boolean isContentXml() {
		return isXml;
	}

	protected boolean pollMetrics() {
		// No-op if not overridden by subclass for now
		return true;
	}

	private class MetricPoller implements Runnable {
		public void run() {
			List<String> typesToPoll = config.getMetricPollTypes();
			if ( typesToPoll == null ) {
				logger.error( "No metric types to poll" );
				return;
			}
			
			ThreadContext.put( "consumerid", config.getId());
			
			while ( isRunning ) {
				// Poll Metrics
				long pollTime = System.currentTimeMillis();
				logger.info( "Polling Metrics..." );
				isRunning = pollMetrics();  // If thread interrupted will set false
				
				// Sleep until next poll cycle
				if ( isRunning ) {
					long nextPoll = pollTime + metricPollIntervalSecs * 1000;
					long now = System.currentTimeMillis();
					
					if ( nextPoll > now ) {
						long delay = nextPoll - now;
						
						try {
							logger.info( "Waiting " + delay / 1000 + " seconds until next metric poll" );
							Thread.sleep( delay );
						}
						catch ( InterruptedException ex ) {
							logger.info( "Thread interrupted - terminating" );
							isRunning = false;
						}
					}	
				} // if
			} // while
		} // run
	} // class MetricPoller
}
