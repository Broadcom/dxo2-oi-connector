package com.broadcom.aiops.field.oiconn.file;

import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.OIIntegrator;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.data.*;

/**
 * File-type consumer that reads a de-normalised F5 CSV export and builds four
 * inventory object types (virtual, virtual-address, pool, node) for the
 * OINormalizer pipeline.
 *
 * Expected CSV columns (in any order, matched by header name):
 *   VIP Name, VIP Destination, VIP Port, Pool Name, Pool Members,
 *   Server IP, Server Port
 *
 * Row collection (reading the CSV file) is inherited from CSVFileConsumer;
 * this class only supplies the custom row-processing transform — one CSV
 * row here contributes to several different inventory object types, unlike
 * CSVFileConsumer's default one-row-to-one-item mapping.
 */
public class F5ConfigFileConsumer extends CSVFileConsumer {

	static Logger logger = LoggerFactory.getLogger( F5ConfigFileConsumer.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;

	// <partition>/<env>-<num>-<object-name>
	private static final Pattern NAME_PATTERN = Pattern.compile( "^(.*?)/([DQPT])-(\\d+).*$" );

	// <partition>/<value>  (used for VIP Destination)
	private static final Pattern DEST_PATTERN = Pattern.compile( "^(.*?)/(.+)$" );

	private static final Map<String, String> WELL_KNOWN_PORTS;
	static {
		Map<String, String> m = new HashMap<String, String>();
		m.put( "http",    "80" );
		m.put( "https",   "443" );
		m.put( "snmp",    "162" );
		m.put( "ftp",     "21" );
		m.put( "ssh",     "22" );
		m.put( "telnet",  "23" );
		m.put( "smtp",    "25" );
		m.put( "dns",     "53" );
		WELL_KNOWN_PORTS = Collections.unmodifiableMap( m );
	}

	public F5ConfigFileConsumer( ConsumerConfig cfg, BlockingQueue<PolledPayload> normalizeQ ) {
		super( cfg, normalizeQ );
	}

	@Override
	protected void pollInventory() {
		ArrayNode rows = collectRows();

		// In-memory collections built during this poll cycle's scan
		Map<String, ObjectNode> virtuals         = new LinkedHashMap<String, ObjectNode>();
		Map<String, ObjectNode> virtualAddresses = new LinkedHashMap<String, ObjectNode>();
		Map<String, ObjectNode> pools            = new LinkedHashMap<String, ObjectNode>();
		List<ObjectNode>        nodes            = new ArrayList<ObjectNode>();
		Map<String, ObjectNode> devices          = new LinkedHashMap<String, ObjectNode>();

		int rowCnt = 0, errCnt = 0;

		for ( JsonNode rowNode : rows ) {
			++rowCnt;
			try {
				processRow( (ObjectNode) rowNode, virtuals, virtualAddresses, pools, nodes, devices );
			}
			catch ( Exception ex ) {
				++errCnt;
				logger.error( "Error processing row " + rowCnt + ": " + ex.getMessage() );
			}
		}

		logger.info( "CSV scan complete: " + rowCnt + " rows, " + errCnt + " errors. "
				+ "Objects: " + virtuals.size() + " VIPs, "
				+ virtualAddresses.size() + " VIP addresses, "
				+ pools.size() + " pools, "
				+ nodes.size() + " nodes" );

		// Enqueue all collected objects for normalization
		int queued = 0;
		queued += enqueueAll( "virtual",         virtuals.values() );
		queued += enqueueAll( "virtual-address", virtualAddresses.values() );
		queued += enqueueAll( "pool",            pools.values() );
		queued += enqueueAll( "node",            nodes );
		queued += enqueueAll( "F5Device",        devices.values() );
		logger.info( "Enqueued " + queued + " inventory items" );
	}

	/**
	 * Process one CSV row and accumulate objects into the four collections.
	 * VIPs and virtual-addresses are de-duplicated by their full path id.
	 * Pools are de-duplicated by name; pool members are de-duplicated within
	 * each pool.  Nodes are not de-duplicated across pools.
	 */
	private void processRow( ObjectNode row,
	                         Map<String, ObjectNode> virtuals,
	                         Map<String, ObjectNode> virtualAddresses,
	                         Map<String, ObjectNode> pools,
	                         List<ObjectNode> nodes,
	                         Map<String, ObjectNode> devices ) {

		String vipName    = col( row, "VIP Name" );
		String vipDest    = col( row, "VIP Destination" );
		String vipPort    = resolvePort( col( row, "VIP Port" ) );
		String poolName   = col( row, "Pool Name" );
		String memberName = col( row, "Pool Members" );
		String serverIp   = col( row, "Server IP" );
		String serverPort = resolvePort( col( row, "Server Port" ) );
		String device     = col( row, "Device" );

		// --- virtual ---
		if ( vipName != null ) {
			ObjectNode v = virtuals.get( vipName );
			if ( v == null ) {
				v = nf.objectNode();
				v.put( "id", vipName );
				v.put( "name", nameAfterSlash( vipName ) );
				Matcher m = NAME_PATTERN.matcher( vipName );
				if ( m.matches() ) {
					v.put( "partition", m.group( 1 ) );
					v.put( "app_id",    "APP-" + m.group( 3 ) );
					v.put( "app_env",   envLabel( m.group( 2 ) ) );
				}
				if ( vipDest != null ) {
					v.put( "destination", vipDest );
					Matcher dm = DEST_PATTERN.matcher( vipDest );
					if ( dm.matches() )
						v.put( "ipAddress", dm.group( 2 ) );
				}
				if ( poolName != null )
					v.put( "pool", poolName );
				virtuals.put( vipName, v );
			}
			// Backfill Device from any row for this VIP, in case the row that
			// first created the entry didn't carry a value.
			if ( device != null && !v.has( "Device" ) )
				v.put( "Device", device );
		}

		// --- virtual-address ---
		if ( vipDest != null ) {
			ObjectNode va = virtualAddresses.get( vipDest );
			if ( va == null ) {
				va = nf.objectNode();
				va.put( "id", vipDest );
				Matcher m = DEST_PATTERN.matcher( vipDest );
				if ( m.matches() ) {
					va.put( "partition", m.group( 1 ) );
					va.put( "address",   m.group( 2 ) );
				}
				if ( vipPort != null )
					va.put( "port", vipPort );
				virtualAddresses.put( vipDest, va );
			}
			if ( device != null && !va.has( "Device" ) )
				va.put( "Device", device );
		}

		// --- pool ---
		if ( poolName != null ) {
			ObjectNode pool = pools.get( poolName );
			if ( pool == null ) {
				pool = nf.objectNode();
				pool.put( "id", poolName );
				pool.put( "name", nameAfterSlash( poolName ) );
				Matcher m = NAME_PATTERN.matcher( poolName );
				if ( m.matches() ) {
					pool.put( "partition", m.group( 1 ) );
					pool.put( "app_id",    "APP-" + m.group( 3 ) );
					pool.put( "app_env",   envLabel( m.group( 2 ) ) );
				}
				pool.set( "members", nf.objectNode() );
				pools.put( poolName, pool );
			}
			if ( device != null && !pool.has( "Device" ) )
				pool.put( "Device", device );
			// Add member to pool members sub-object (no duplicates within same pool)
			if ( memberName != null ) {
				ObjectNode members = (ObjectNode) pool.get( "members" );
				if ( !members.has( memberName ) )
					members.put( memberName, "" );
			}
		}

		// --- node (not de-duplicated across pools) ---
		if ( memberName != null ) {
			ObjectNode node = nf.objectNode();
			node.put( "id",   memberName );
			String parsedName = parseMemberName( memberName );
			node.put( "name", parsedName );
			if ( !parsedName.startsWith( "_auto_" ) ) {
				node.put( "fqdn", parsedName );
				int dotPos = parsedName.indexOf( '.' );
				if ( dotPos != -1 )
					node.put( "hostname", parsedName.substring( 0, dotPos ) );
			}
			if ( serverIp != null ) {
				node.put( "raw_ipaddress", serverIp );
				if ( isValidIpAddress( serverIp ) )
					node.put( "address", serverIp );
			}
			if ( serverPort != null ) node.put( "port", serverPort );
			nodes.add( node );
		}

		// --- F5Device (one per unique Device name) ---
		if ( device != null && !devices.containsKey( device ) ) {
			ObjectNode d = nf.objectNode();
			d.put( "id",   device );
			d.put( "name", device );
			devices.put( device, d );
		}
	}

	/** Enqueue a collection of ObjectNodes as PolledPayloads; returns count queued. */
	private int enqueueAll( String mdrType, Iterable<ObjectNode> objects ) {
		int count = 0;
		for ( ObjectNode obj : objects ) {
			try {
				PolledInvItem item = invRepo.addItem( mdrType, obj );
				PolledPayload payload = new PolledPayload(
						dsConfig.getProduct(), DataCategory.INVENTORY, item, normCfg, tasRepo );

				long waitSecs = 10;
				int waitCnt = 0;
				while ( !processQ.offer( payload, waitSecs, TimeUnit.SECONDS ) ) {
					logger.warn( "Waiting for normalizer queue" );
					if ( ++waitCnt > 5 ) waitSecs *= 2;
				}
				++count;
				logger.debug( "Queued " + mdrType + ": " + item.getName() );
			}
			catch ( InvalidDataException ex ) {
				logger.error( "Unable to create " + mdrType + " item: " + ex.getMessage() );
			}
			catch ( InterruptedException ex ) {
				Thread.currentThread().interrupt();
				logger.warn( "Thread interrupted while queuing " + mdrType );
				break;
			}
		}
		return count;
	}

	@Override
	protected void pollTopology() {
		List<TASRelationship> rels = new ArrayList<TASRelationship>();

		PolledInvItem invItem;

		// Map Pools to nodes
		for ( TASRepoItem repoItem : tasRepo.getItemsByMdrType( "pool" ) ) {
			logger.debug( "Processing pool " + repoItem.getVertex().getName() );
			invItem = repoItem.getPolledItem();

			ObjectNode poolMembers = (ObjectNode) invItem.getPayload().getNode().get( "members" );
			if ( poolMembers != null ) {
				Iterator<String> iter = poolMembers.fieldNames();
				String memberName;
				while ( iter.hasNext() ) {
					memberName = iter.next();
					logger.debug( "Raw member name: " + memberName );
					String[] tokens = memberName.split( ":" );
					if ( tokens.length == 2 )
						memberName = tokens[0];
					logger.debug( "Looking for endpoint: " + memberName );

					PolledInvItem childNode = invRepo.getItem( "node", memberName );
					if ( childNode != null ) {
						TASVertex childVertex = childNode.getVertex();
						if ( childVertex != null ) {
							TASRelationship rel = new TASRelationship( invItem.getVertex(), childVertex, "contains" );
							rels.add( rel );
							logger.debug( "Added relationship " + rel.toString() );
						}
						else {
							logger.debug( "Child vertex is null" );
						}
					}
					else {
						logger.debug( "Node " + memberName + " not found in polled inv repo" );
					}
				}
			}
		}

		// Map VIPs to pools & VIPAddresses
		for ( TASRepoItem repoItem : tasRepo.getItemsByMdrType( "virtual" ) ) {
			logger.debug( "Processing vip " + repoItem.getVertex().getName() );
			invItem = repoItem.getPolledItem();

			// Map VIP to its pool
			String poolName = invItem.getPayload().get( "pool" );
			if ( poolName != null ) {
				PolledInvItem poolItem = invRepo.getItem( "pool", poolName );
				if ( poolItem != null ) {
					TASVertex childVertex = poolItem.getVertex();
					if ( childVertex != null ) {
						TASRelationship rel = new TASRelationship( invItem.getVertex(), childVertex, "contains" );
						rels.add( rel );
						logger.debug( "Added relationship " + rel.toString() );
					}
					else {
						logger.debug( "Child vertex is null" );
					}
				}
				else {
					logger.debug( "Pool " + poolName + " not found" );
				}
			}

			// Map VIP to its virtual-address
			String destination = invItem.getPayload().get( "destination" );
			if ( destination != null ) {
				if ( destination.indexOf( ':' ) > 0 )
					destination = destination.substring( 0, destination.indexOf( ':' ) );
				PolledInvItem vipAddress = invRepo.getItem( "virtual-address", destination );
				if ( vipAddress != null ) {
					TASVertex parentVertex = vipAddress.getVertex();
					if ( parentVertex != null ) {
						TASRelationship rel = new TASRelationship( parentVertex, invItem.getVertex(), "contains" );
						rels.add( rel );
						logger.debug( "Added relationship " + rel.toString() );
					}
					else {
						logger.debug( "Child vertex is null" );
					}
				}
				else {
					logger.debug( "VIP Address " + destination + " not found" );
				}
			}
		}

		// Map LoadBalancer (F5Device) to its VIPs (contains)
		for ( TASRepoItem repoItem : tasRepo.getItemsByMdrType( "virtual" ) ) {
			logger.debug( "Processing vip for LB mapping " + repoItem.getVertex().getName() );
			invItem = repoItem.getPolledItem();
			TASVertex vipVertex = invItem.getVertex();
			if ( vipVertex == null ) continue;

			String deviceName = invItem.getPayload().get( "Device" );
			if ( deviceName == null ) continue;

			PolledInvItem lbItem = invRepo.getItem( "F5Device", deviceName );
			if ( lbItem == null ) {
				logger.debug( "F5Device not found for: " + deviceName );
				continue;
			}
			TASVertex lbVertex = lbItem.getVertex();
			if ( lbVertex == null ) continue;

			TASRelationship rel = new TASRelationship( lbVertex, vipVertex, "contains" );
			rels.add( rel );
			logger.debug( "Added LB->VIP relationship " + rel.toString() );
		}

		// Map pre-existing Application vertices to their VIPs (dependson)
		for ( TASRepoItem repoItem : tasRepo.getItemsByMdrType( "virtual" ) ) {
			invItem = repoItem.getPolledItem();
			TASVertex vipVertex = invItem.getVertex();
			if ( vipVertex == null ) continue;

			String appId  = invItem.getPayload().get( "app_id" );
			String appEnv = invItem.getPayload().get( "app_env" );
			if ( appId == null || appEnv == null || "OTH".equals( appEnv ) ) continue;

			String appExternalId = "CUSTOM:Application:" + appId + ":" + appEnv;
			TASRelationship rel = new TASRelationship( appExternalId, vipVertex.getId(), "DependsOn" );
			rels.add( rel );
			logger.debug( "Added App->VIP relationship " + rel.toString() );
		}

		// Build device → distinct Application externalId mapping, then emit LB → Application (IsUsedBy)
		Map<String, Set<String>> lbToApps = new LinkedHashMap<String, Set<String>>();
		for ( TASRepoItem repoItem : tasRepo.getItemsByMdrType( "virtual" ) ) {
			invItem = repoItem.getPolledItem();
			String deviceName = invItem.getPayload().get( "Device" );
			String appId      = invItem.getPayload().get( "app_id" );
			String appEnv     = invItem.getPayload().get( "app_env" );
			if ( deviceName == null || appId == null || appEnv == null || "OTH".equals( appEnv ) ) continue;
			String appExternalId = "CUSTOM:Application:" + appId + ":" + appEnv;
			Set<String> appSet = lbToApps.get( deviceName );
			if ( appSet == null ) {
				appSet = new LinkedHashSet<String>();
				lbToApps.put( deviceName, appSet );
			}
			appSet.add( appExternalId );
		}
		for ( Map.Entry<String, Set<String>> entry : lbToApps.entrySet() ) {
			PolledInvItem lbItem = invRepo.getItem( "F5Device", entry.getKey() );
			if ( lbItem == null ) continue;
			TASVertex lbVertex = lbItem.getVertex();
			if ( lbVertex == null ) continue;
			for ( String appExternalId : entry.getValue() ) {
				TASRelationship rel = new TASRelationship( lbVertex.getId(), appExternalId, "IsUsedBy" );
				rels.add( rel );
				logger.debug( "Added LB->App relationship " + rel.toString() );
			}
		}

		logger.info( "Creating batch of " + rels.size() + " relationships" );
		TASDocument tasdoc = new TASDocument();
		for ( TASRelationship rel : rels )
			tasdoc.addRel( rel );

		if ( !postTASDoc( tasdoc ) )
			logger.error( "Error posting relationships to TAS" );
		else
			logger.info( rels.size() + " relationships queued" );
	}

	private boolean postTASDoc( TASDocument doc ) {
		BlockingQueue<TASDocument> ingestQ = OIIntegrator.getInstance().getTASIngestQ();
		try {
			while ( !ingestQ.offer( doc, 10, TimeUnit.SECONDS ) )
				logger.warn( "Waiting for ingestion queue" );
			logger.debug( "Added batch to TAS ingestion queue" );
			return true;
		}
		catch ( InterruptedException ex ) {
			Thread.currentThread().interrupt();
			return false;
		}
	}

	/** Convert a named port to its numeric string equivalent; pass through unknowns. */
	private String resolvePort( String raw ) {
		if ( raw == null || raw.trim().isEmpty() ) return null;
		String resolved = WELL_KNOWN_PORTS.get( raw.trim().toLowerCase() );
		return resolved != null ? resolved : raw.trim();
	}

	/** Map the environment letter from the F5 name to a human-readable label. */
	private static String envLabel( String letter ) {
		switch ( letter ) {
			case "D": return "Dev";
			case "Q": return "QA";
			case "P": return "Prod";
			case "T": return "Test";
			default:  return "OTH";
		}
	}

	/** Return the substring after the last '/' in a path — the object's name. */
	private static String nameAfterSlash( String path ) {
		int pos = path.lastIndexOf( '/' );
		return pos >= 0 ? path.substring( pos + 1 ) : path;
	}

	/** For values of the form "<env>/<name>", returns just the <name> portion; otherwise returns the value unchanged. */
	private static String parseMemberName( String raw ) {
		Matcher m = DEST_PATTERN.matcher( raw );
		return m.matches() ? m.group( 2 ) : raw;
	}

	private static final Pattern IPV4_PATTERN = Pattern.compile(
			"^(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\." +
			"(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\." +
			"(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\." +
			"(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$" );

	/** Returns true if the value is a well-formed IPv4 address. */
	private static boolean isValidIpAddress( String value ) {
		return value != null && IPV4_PATTERN.matcher( value.trim() ).matches();
	}

	/**
	 * Return the trimmed value of a named CSV column, or null if the column is
	 * absent or blank.
	 */
	private static String col( ObjectNode row, String colName ) {
		if ( !row.has( colName ) ) return null;
		String v = row.get( colName ).asText().trim();
		return v.isEmpty() ? null : v;
	}

}
