package com.broadcom.aiops.field.oiconn.data;

import org.apache.logging.log4j.*;
import com.fasterxml.jackson.databind.node.*;

public class TASRelationship extends Relationship {
	
	static final Logger logger = LogManager.getLogger( TASRelationship.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	
	String source, target;
	String sourceName, targetName;

	String semantic = null;

	public TASRelationship( TASVertex _src, TASVertex _target ) {
		source = _src.getId();
		target = _target.getId();
		sourceName = _src.getName();
		targetName = _target.getName();
	}

	public TASRelationship( String _src, String _target ) {
		source = _src;
		target = _target;
	}
	
	public TASRelationship( TASVertex _src, TASVertex _target, String _semantic ) {
		this( _src, _target );
		setSemantic( _semantic );
	}
	
	public TASRelationship( String _src, String _target, String _semantic ) {
		this( _src, _target);
		setSemantic( _semantic );
	}
	
	public String getSource() {
		return source;
	}
	
	public String getTarget() {
		return target;
	}
		
	public void setSemantic( String sem ) {
		semantic = sem;
	}
	
	public ObjectNode getJson() {
		ObjectNode rel = nf.objectNode();
		
		rel.put( "sourceExternalId", source );
		rel.put( "targetExternalId", target );
		
		if ( semantic != null ) {
			ObjectNode attributes = nf.objectNode();
			attributes.put( "semantic", semantic );
			rel.set( "attributes", attributes);
		}
			
		return rel;
	}

	@Override
	public String toString() {
		return "{ source = " + displayName( source, sourceName )
				+ ", target = " + displayName( target, targetName )
				+ ( semantic != null ? ", semantic = " + semantic : "" ) + " }";
	}

	private static String displayName( String id, String name ) {
		return name != null ? name + " (" + id + ")" : id;
	}

}
