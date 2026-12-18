package com.broadcom.aiops.field.oiconn.rest;

import java.util.*;
import java.util.concurrent.BlockingQueue;

import org.apache.commons.httpclient.NameValuePair;
import org.slf4j.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.OIIntegrator;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.data.*;
import com.broadcom.aiops.field.oiconn.data.nass.*;

public class AriaOpsConsumer extends RESTConsumer {
	static Logger logger = LoggerFactory.getLogger(AriaOpsConsumer.class);

	List<String> vCenterFilter;
	AriaInventoryRepo ariaInvRepo;

	public AriaOpsConsumer(ConsumerConfig _config, BlockingQueue<PolledPayload> outQ) {
		super(_config, outQ);
		// TODO Auto-generated constructor stub
	}
	
	@Override
	public boolean extraInit() {
		boolean retval = false;
		
		ariaInvRepo = new AriaInventoryRepo( config, "VMware" );
		invRepo = ariaInvRepo;
		
		try {
			vCenterFilter = config.getSettings().getAsList( "vcenters" );
			retval = true;
		}
		catch ( NullPointerException ex ) {
			logger.error( "Error processing config parameters", ex );
		}
		
		return retval;
	}
	
	@Override
	protected void pollInventory() {

		boolean success;

		NameValuePair[] queryParms = {
			new NameValuePair( "adapterKind", "VMWARE" ),
			new NameValuePair( "resourceKind", "VMWareAdapter Instance" ),
			new NameValuePair( "_no_links", "true" )
		};

		Map<String,String> vCenters = new HashMap<String,String>();
		try { 
			JsonNode respNode = mdrConn.executeGetJson( "/suite-api/api/resources", queryParms );
			ArrayNode vCenterArr = ( ArrayNode ) respNode.get( "resourceList" );
			
			if ( logger.isTraceEnabled() )
				logger.trace( "VCenter Response: " + mdrConn.getResponse() );
			
			for ( JsonNode o : vCenterArr ) {
				String vCenterName = o.get( "resourceKey" ).get( "name" ).asText();
				String id = o.get( "identifier" ).asText();
				
				logger.debug( "Adding vcenter: " + vCenterName + " (" + id + ")" );
				
				vCenters.put( vCenterName, id );
			}
		}
		catch ( Exception ex ) {
			logger.error( "Error processing vCenters" );
			return;
		}
		
		for ( String vCenterName : vCenterFilter ) {
			logger.info( "Processing vCenter: " + vCenterName );
			
			String vCenterId = vCenters.get( vCenterName );
			
			if ( vCenterId == null ) {
				logger.warn( "vCenter " + vCenterName + " not found" );
				continue;
			}
			
			logger.info( "Found vCenter : " + vCenterId );
			Map<String,String> dataCenters = getDataByType( vCenterId, "DataCenter" );
			
			Map<String,String> clusters = getDataByType( vCenterId, "ClusterComputeResource" );
			
			// Process hosts by cluster and return map of host/cluster relationships
			Map<String,Set<String>> hostsByCluster = getHostsByCluster( vCenterName, clusters );
			
		}
		
		// Now go back through all the hosts in the repo and get their VM data & relationships
		Map<String,Set<String>> vmsByHost = getVMsByHost();
		
		// Post to OI
		logger.info( "Posting to OI" );
		ariaInvRepo.postInvToTAS();
		ariaInvRepo.postRelsToTAS();
		
	}
	
	Map<String,String> getDataByType( String vCenterId, String resourceType ) {
		Map<String,String> objMap = new HashMap<String,String>();
		
		logger.info( "Getting " + resourceType + " objects" );
		
		// Get DataCenters
		NameValuePair[] queryParms = {
			new NameValuePair( "adapterInstanceId", vCenterId ),
			new NameValuePair( "resourceKind", resourceType),
			new NameValuePair( "_no_links", "true" )
		};
		
		try {
			JsonNode respNode = mdrConn.executeGetJson( "/suite-api/api/resources", queryParms );
			ArrayNode dcArr = ( ArrayNode ) respNode.get( "resourceList" );

			for ( JsonNode o : dcArr ) {
				String objName = o.get( "resourceKey" ).get( "name" ).asText();
				String objId = o.get( "identifier" ).asText();
				logger.info( "Adding " + resourceType + " - " + objName + " : " + objId );
				objMap.put( objName, objId );
			}
			
		}
		catch ( Exception ex ) {
			logger.error( "Error getting " + resourceType + " objects", ex );
		}

		return objMap;
		
	}
	
	Map<String,Set<String>> getHostsByCluster( String vCenterName, Map<String,String> clusters ) {
		Map<String,Set<String>> hostsByCluster = new HashMap<String,Set<String>>();
		
		int addCnt = 0; 
		for ( String clusterName : clusters.keySet() ) {
			logger.info( "Getting Hosts for Cluster " + clusterName );
			
			Set<String> hostList = new HashSet<String>();
			
			String clusterId = clusters.get( clusterName );
			ArrayNode hostsArr = getChildrenByType( clusterId, "HostSystem" );
			
			
			for ( JsonNode hostObj : hostsArr ) {
				try {
					String id = hostObj.get( "identifier" ).asText();
					hostList.add( id );
					String fullName = hostObj.get( "resourceKey" ).get( "name" ).asText();
					logger.info( "Adding host " + fullName );
					String shortName = Utils.getShortName( fullName);
					AriaInventoryItem item = ariaInvRepo.add( "HostSystem", id, fullName, hostObj );
					item.initVertex( "VMware", false );
					item.getVertex().addAttr( "fqdn", fullName );
					item.getVertex().addAttr( "hostname", shortName );
					item.getVertex().addAttr( "dx_hostname", shortName );
					item.getVertex().addAttr( "vm_cluster", clusterName );
					item.getVertex().addAttr( "vcenter", vCenterName );
					//logger.info( "Added host " + fullName );
					++addCnt;
					
					tasRepo.addToRepo( item.getVertex(), item );
				}
				catch ( Exception ex ) {
					logger.error( "Error processing json", ex );
				}	
				
				if ( addCnt >= maxRecs )
					break;
			}
			
			hostsByCluster.put( clusterId, hostList );
			
			if ( addCnt >= maxRecs )
				break;
		}
		
		logger.info( addCnt + " hosts added to repo" );
		
		return hostsByCluster;
	}
	
	Map<String,Set<String>> getVMsByHost() {
		Map<String,Set<String>> vmsByHost = new HashMap<String,Set<String>>();
		
		int addCnt = 0;
		for ( AriaInventoryItem item : ariaInvRepo.getByMdrType( "HostSystem" )) {
			logger.info( "Getting VMs for Host " + item.getName() );
			
			Set<String> vmList = new HashSet<String>();
			
			ArrayNode vmArr = getChildrenByType( item.getId(), "VirtualMachine" );
			
			for ( JsonNode vmObj : vmArr ) {
				try {
					String id = vmObj.get( "identifier" ).asText();
					vmList.add( id );
					String vmName = vmObj.get( "resourceKey" ).get( "name" ).asText();
					AriaInventoryItem vmItem = ariaInvRepo.add( "VirtualMachine", id, vmName, vmObj );
					String shortName = vmName;
					if ( vmName.contains( "." ))
						shortName = Utils.getShortName( vmName );
					vmItem.initVertex( "VMware", false );
					vmItem.getVertex().addAttr( "fqdn",  vmName );;
					vmItem.getVertex().addAttr( "hostname", shortName );
					vmItem.getVertex().addAttr( "dx_hostname", shortName );
					vmItem.getVertex().addAttr( "esxhost", item.getName() );
					vmItem.getVertex().addAttr( "vm_cluster", item.getVertex().getAttr( "vm_cluster" ) );
					vmItem.getVertex().addAttr( "vcenter", item.getVertex().getAttr("vcenter" ) );
					logger.info( "Added Virtual Machine " + vmName );
					++addCnt;
					
					tasRepo.addToRepo( vmItem.getVertex(), vmItem );
					ariaInvRepo.addRelMdr( vmItem.getId(), item.getId(), "IsHostedBy" );
				}
				catch ( Exception ex ) {
					logger.error( "Error processing VM Json" );
				}
				
				if ( addCnt > maxRecs ) 
					break;
			}
			
			vmsByHost.put( item.getId(), vmList );
		}
		
		logger.info( addCnt + " VMs added to repo " );
		
		return vmsByHost;
	}
	
	ArrayNode getChildrenByType( String parentId, String resourceKind ) {
		ArrayNode retArr = null;
		
		NameValuePair[] queryParams = {
			new NameValuePair( "parentId", parentId ),
			new NameValuePair( "resourceKind", resourceKind ),
			new NameValuePair( "_no_links", "true" )
		};
		
		try {
			JsonNode respNode = mdrConn.executeGetJson( "/suite-api/api/resources", queryParams );
			retArr = (ArrayNode) respNode.get( "resourceList" );
		}
		catch ( Exception ex ) {
			logger.error( "Error getting hosts", ex );
		}

		return retArr;
	}
	
	protected boolean pollMetrics() {
		boolean retval = true;
		
		long endTime = (System.currentTimeMillis() - System.currentTimeMillis() % 60000) - 60000;  // Go back between 1 and 2 minutes to decrease likelihood of missing data
		if ( lastMetricEndTime == -1 ) 
			lastMetricEndTime = endTime - ( metricPollIntervalSecs * 1000 );
		else
			lastMetricEndTime = Math.max( lastMetricEndTime, endTime - 1800000 );  // Max reachback = 30 minutes
		long beginTime = lastMetricEndTime;
		
		String beginTimeStr = Long.toString( beginTime );
		String endTimeStr = Long.toString( endTime );
		
		final NameValuePair[] baseList = new NameValuePair[] { 
				new NameValuePair( "currentOnly", "false" ), new NameValuePair( "metrics", "true" ), new NameValuePair( "_no_links", "true" )
		};
		
		// Loop through inventory items by polltype
		for ( String mdrType : config.getMetricPollTypes() ) {
			Map<String,MetricPollConfig> pollCfgMap = metPollCfgRepo.getByTypNameMap( mdrType );

			Collection<MetricPollConfig> pollConfigs = null;
			if ( pollCfgMap != null )
				pollConfigs = pollCfgMap.values();
			
			if ( pollConfigs == null || pollConfigs.size() == 0 ) {
				logger.debug( "No Metric Poll Configs for type " + mdrType );
				continue;
			}
			
			Collection<? extends PolledInvItem> itemsToPoll = invRepo.getAllByType( mdrType );
			if ( itemsToPoll.size() == 0 ) {
				logger.debug( "No inventory items of type " + mdrType );
				continue;
			}
			
			logger.info( "Polling type " + mdrType );
			
			// Get a copy of the static parms
			ArrayList<NameValuePair> baseQueryParms = new ArrayList<NameValuePair>( Arrays.asList( baseList ));
			MetricDataBundle bundle = new MetricDataBundle( metricRepo );
			
			// Add time range parms
			baseQueryParms.add( new NameValuePair( "begin", beginTimeStr ));
			baseQueryParms.add( new NameValuePair( "end", endTimeStr ));
			
			// Add the stat kaye to the query parms
			for ( MetricPollConfig cfg : pollConfigs ) 
				baseQueryParms.add( new NameValuePair( "statKey", cfg.getPayloadName() ));
			
			// Now iterate through the inventory data 10 at a time and query the data
			List<NameValuePair> queryParms = new ArrayList<>( baseQueryParms );
			Map<String, PolledInvItem> itemMap = new HashMap<String, PolledInvItem>();
			int itemCnt = 0;
			boolean pollok = true;
			
			if ( logger.isTraceEnabled() ) {
				StringBuilder sb = new StringBuilder();
				for ( NameValuePair pair : queryParms ) {
					sb.append( pair.getName()).append( "=" ).append( pair.getValue() ).append( ", " );
				}
				logger.trace( "Base Query Parms: " + sb.toString() );
			}
			
			logger.info( "Polling " + pollConfigs.size() + " metrics for " + itemsToPoll.size() + " items" );
			for( PolledInvItem item : itemsToPoll ) {
				queryParms.add( new NameValuePair( "resourceId", item.getKey() ));
				itemMap.put( item.getKey(), item );
				if ( ++itemCnt % metricInvQueryBatch == 0 ) { 
					pollok = queryAndProcessMetricBatch( "/suite-api/api/resources/stats", queryParms.toArray(new NameValuePair[0]), bundle, itemMap );
					queryParms = new ArrayList<>( baseQueryParms );
					itemMap = new HashMap<String, PolledInvItem>();
					if ( !pollok )
						break;
				}
			}
			
			if ( pollok && queryParms.size() > 0 ) 
				pollok = queryAndProcessMetricBatch( "/suite-api/api/resources/stats", queryParms.toArray(new NameValuePair[0]), bundle, itemMap );

			if ( pollok ) {
				if ( bundle.size() > 0 )  // Publish whatever we retrieved successfully
					bundle.publishBundle();
				lastMetricEndTime = endTime;  // Only update this after a successful poll
			}
		}
		
		return retval;
	}
	
	boolean queryAndProcessMetricBatch( String uri, NameValuePair[] queryParms, MetricDataBundle metricBundle, Map<String,PolledInvItem> itemMap ) {
		boolean pollok = false;
		
		JsonNode results = mdrConn.executeGetJson( uri, queryParms );
		if ( results == null ) // assume an error
			return false;
		
		if ( logger.isTraceEnabled() && logMetrics )
			logger.trace( "Results: " + mdrConn.getResponse() );
		
		int pointCnt = 0;
		try { 
			for ( JsonNode node : ((ArrayNode) results.get( "values" )) ) {
				ObjectNode objNode = (ObjectNode) node;
				
				String id = Utils.getJsonProperty( objNode, "resourceId", null );
				if ( id != null ) {
					for ( JsonNode o : (ArrayNode) objNode.get( "stat-list").get( "stat" ) ) {
						ObjectNode statNode = (ObjectNode) o;
						PolledInvItem invItem = itemMap.get( id );
						if ( invItem != null ) {
							String statKey = statNode.get( "statKey" ).get( "key" ).asText();
							Metric metric = invItem.getMetric( statKey );
							if ( metric != null ) {
								ArrayNode timestampArr = (ArrayNode) statNode.get( "timestamps" );
								ArrayNode dataArr = (ArrayNode) statNode.get( "data" );
								
								for ( int j = 0; j < Math.min( timestampArr.size(), dataArr.size() ); ++ j ) {
									long timestamp = timestampArr.get( j ).asLong();
									long epoch = ( timestamp + 500 ) / 1000;
									double value = dataArr.get( j ).asDouble();
									
									value = metric.getPollConfig().adjustValue( value );
									
									metricBundle.addDataPoint( metric, epoch, value, 1, 60, value, value);
									++pointCnt;
								}
							}
							else 
								logger.warn( "Metric not found for " + invItem.getName() + " and metric name '" + statKey + "'" );
						}
						else
							logger.warn( "Inventory item not found for id = " + id );
					}
				}
				else
					logger.warn( "resourceId attribute not found" );
			}
			pollok = true;
			logger.debug( pointCnt + " points added to bundle" );
		}
		catch ( Exception ex ) {
			logger.error( "Error parsing metric resultset: " + ex.getMessage(), ex );
		}
		
		return pollok;
	}

}
 
