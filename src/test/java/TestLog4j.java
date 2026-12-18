
import java.util.*;

import org.apache.logging.log4j.*;
import org.apache.logging.log4j.core.config.Configurator;

public class TestLog4j {
	public static Logger logger = LogManager.getLogger( "consumer.test" );

    public static void main(String[] args) {
    	
    	Configurator.initialize( null, "./config/log4j2.xml" );
    	System.out.println("Logger name: " + logger.getName());
    	ThreadContext.put("consumerLogger", "consumer_test");
        logger.info("Test message for consumer.test");
    }
}
 
