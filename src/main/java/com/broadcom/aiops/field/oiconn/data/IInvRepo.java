package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;

import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

public interface IInvRepo {
	public Collection<? extends PolledInvItem> getAllByType( String mdrType );
	public PolledInvItem getItem( String mdrType, String key );
	public PolledInvItem addItem( String key, JsonNode node ) throws InvalidDataException;

}
 
