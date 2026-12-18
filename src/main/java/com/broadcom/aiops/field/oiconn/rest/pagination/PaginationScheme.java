package com.broadcom.aiops.field.oiconn.rest.pagination;

import java.util.function.*;

import com.fasterxml.jackson.databind.node.*;
import com.broadcom.aiops.field.utils.*;

public enum PaginationScheme {
	ATTR(ByResponseAttrPagination::new);
	
	private final Function<ObjectNode, APaginationScheme> factory;
	
	PaginationScheme( Function<ObjectNode, APaginationScheme> _factory ) {
		factory = _factory;
	}
	
	public APaginationScheme create ( ObjectNode settings ) {
		return factory.apply( settings );
	}
	
	public static APaginationScheme createPaginationScheme( String schemeType, ObjectNode settings ) throws InvalidConfigurationException {
		try {
			return valueOf( schemeType.toUpperCase()).create( settings );
		}
		catch ( IllegalArgumentException ex ) {
			throw new InvalidConfigurationException( "Unsupported pagination scheme - " + schemeType, ex );
		}
	}

}
 
