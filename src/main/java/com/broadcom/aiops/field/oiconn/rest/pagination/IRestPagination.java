package com.broadcom.aiops.field.oiconn.rest.pagination;

import java.util.*;

import org.slf4j.*;
import com.fasterxml.jackson.databind.*;

public interface IRestPagination {
	public JsonNode getNextPageResults( JsonNode prevPgResults );
}
 
