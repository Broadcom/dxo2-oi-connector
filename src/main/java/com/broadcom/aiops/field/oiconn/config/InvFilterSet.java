package com.broadcom.aiops.field.oiconn.config;

import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;

/**
 * Holds the parsed inclfilter/exclfilter clauses (plus any reqattrs-synthesized
 * clauses) for one data-category settings block, and exposes the combined
 * include/exclude decision for a collected payload (a REST JSON entry or a CSV row).
 *
 * An item is included if it satisfies every inclfilter clause (or none are configured)
 * and does not satisfy every exclfilter clause (exclusion wins on conflict).
 */
public class InvFilterSet {
	static Logger logger = LoggerFactory.getLogger( InvFilterSet.class );

	// "Contains a non-whitespace character" -- used to synthesize reqattrs clauses.
	private static final String REQ_ATTR_PATTERN = ".*\\S.*";

	private List<AttrFilterClause> inclClauses = new ArrayList<AttrFilterClause>();
	private List<AttrFilterClause> exclClauses = new ArrayList<AttrFilterClause>();

	private InvFilterSet() {
	}

	public static InvFilterSet parse( JsonObject categorySettings ) throws InvalidConfigurationException {
		InvFilterSet filterSet = new InvFilterSet();

		if ( categorySettings == null )
			return filterSet;

		ObjectNode settingsNode = categorySettings.getNode();

		filterSet.inclClauses = parseClauseList( settingsNode, "inclfilter" );
		filterSet.exclClauses = parseClauseList( settingsNode, "exclfilter" );

		for ( String attrName : parseReqAttrs( settingsNode.get( "reqattrs" ) ) )
			filterSet.inclClauses.add( new AttrFilterClause( attrName, Collections.singletonList( REQ_ATTR_PATTERN ) ) );

		if ( !filterSet.inclClauses.isEmpty() || !filterSet.exclClauses.isEmpty() )
			logger.info( "Loaded inventory filter: " + filterSet.inclClauses.size() + " inclusion clause(s), "
					+ filterSet.exclClauses.size() + " exclusion clause(s)" );

		return filterSet;
	}

	private static List<AttrFilterClause> parseClauseList( ObjectNode settingsNode, String propName ) throws InvalidConfigurationException {
		List<AttrFilterClause> clauses = new ArrayList<AttrFilterClause>();

		JsonNode listNode = settingsNode.get( propName );
		if ( listNode == null )
			return clauses;

		if ( !( listNode instanceof ArrayNode ) )
			throw new InvalidConfigurationException( "'" + propName + "' must be a list of clauses" );

		for ( JsonNode clauseNode : (ArrayNode) listNode )
			clauses.add( new AttrFilterClause( (ObjectNode) clauseNode ) );

		return clauses;
	}

	/** Accepts a YAML array of attribute names, or a single scalar string of comma-separated names. */
	private static List<String> parseReqAttrs( JsonNode node ) {
		List<String> names = new ArrayList<String>();
		if ( node == null )
			return names;

		if ( node instanceof ArrayNode ) {
			for ( JsonNode n : (ArrayNode) node )
				names.add( n.asText().trim() );
		}
		else {
			for ( String tok : node.asText().split( "," ) ) {
				tok = tok.trim();
				if ( !tok.isEmpty() )
					names.add( tok );
			}
		}

		return names;
	}

	public boolean isIncluded( JsonObject data ) {
		List<AttrFilterClause> failedIncl = nonMatching( inclClauses, data );
		boolean incl = failedIncl.isEmpty();

		boolean excl = !exclClauses.isEmpty() && nonMatching( exclClauses, data ).isEmpty();

		if ( logger.isDebugEnabled() ) {
			if ( !incl )
				logger.debug( "Excluded - failed inclfilter on: " + describeClauses( failedIncl, data ) );
			else if ( excl )
				logger.debug( "Excluded - matched exclfilter on: " + describeClauses( exclClauses, data ) );
		}

		return incl && !excl;
	}

	/** Returns the subset of clauses that do NOT match the given data. */
	private static List<AttrFilterClause> nonMatching( List<AttrFilterClause> clauses, JsonObject data ) {
		List<AttrFilterClause> result = new ArrayList<AttrFilterClause>();

		for ( AttrFilterClause clause : clauses )
			if ( !clause.matches( data ) )
				result.add( clause );

		return result;
	}

	/** Renders each clause (attr + expected patterns) alongside the actual value seen in data, for DEBUG diagnostics. */
	private static String describeClauses( List<AttrFilterClause> clauses, JsonObject data ) {
		StringBuilder sb = new StringBuilder();

		for ( AttrFilterClause clause : clauses ) {
			if ( sb.length() > 0 )
				sb.append( "; " );
			sb.append( clause.toString() ).append( ", actualValue='" ).append( data.get( clause.getAttr() ) ).append( "'" );
		}

		return sb.toString();
	}

}
