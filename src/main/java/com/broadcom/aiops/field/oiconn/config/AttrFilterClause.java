package com.broadcom.aiops.field.oiconn.config;

import java.util.*;
import java.util.regex.*;

import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;

/**
 * One filter clause: an attribute path (dot-notation for JSON, column name for CSV)
 * and a list of values, each compiled as a full-string regex pattern. A clause matches
 * a payload if the attribute is present and any one of its values fully matches the
 * attribute's string value.
 */
public class AttrFilterClause {

	private String attr;
	private List<Pattern> patterns = new ArrayList<Pattern>();

	public AttrFilterClause( ObjectNode clauseNode ) throws InvalidConfigurationException {
		Utils.exceptIfNull( clauseNode, new String[] { "attr", "values" }, "filter clause" );

		attr = clauseNode.get( "attr" ).asText();

		compilePatterns( Utils.getJsonPropertyAsList( clauseNode, "values" ) );
	}

	/** Programmatic constructor used to synthesize a clause (e.g. from reqattrs). */
	public AttrFilterClause( String _attr, List<String> values ) throws InvalidConfigurationException {
		attr = _attr;

		compilePatterns( values );
	}

	private void compilePatterns( List<String> values ) throws InvalidConfigurationException {
		if ( values == null || values.isEmpty() )
			throw new InvalidConfigurationException( "Filter clause on attr '" + attr + "' requires at least one value" );

		for ( String value : values )
			patterns.add( Pattern.compile( value ) );
	}

	public String getAttr() {
		return attr;
	}

	public boolean matches( JsonObject data ) {
		String attrVal = data.get( attr );
		if ( attrVal == null )
			return false;

		for ( Pattern p : patterns )
			if ( p.matcher( attrVal ).matches() )
				return true;

		return false;
	}

	@Override
	public String toString() {
		return "attr='" + attr + "', patterns=" + patterns.toString();
	}

}
