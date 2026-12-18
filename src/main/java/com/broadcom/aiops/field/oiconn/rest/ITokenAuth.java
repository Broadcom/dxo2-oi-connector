package com.broadcom.aiops.field.oiconn.rest;

import com.broadcom.aiops.field.oiconn.connect.*;

public interface ITokenAuth extends IAuthenticate {
	boolean isTokenExpired();
	boolean refreshToken( RESTConnection conn );

	@Override
	default boolean isTokenAuth() {
		return true;
	}
}
