package com.broadcom.aiops.field.oiconn;

import java.util.*;

import org.slf4j.*;

import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

public interface IConsumer extends Runnable {
	public boolean initialize();
	public JsonObject getSettings();
	default boolean extraInit() {
		//Default return true - subclasses may add extra initialization
		return true;
	}
}
