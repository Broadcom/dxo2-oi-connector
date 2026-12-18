package com.broadcom.aiops.field.oiconn.rest;

import com.broadcom.aiops.field.oiconn.connect.*;

public interface IAuthenticate {
	boolean authenticate( RESTConnection conn);
	boolean isTokenAuth();
}
