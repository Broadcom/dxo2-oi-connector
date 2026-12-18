
import java.io.File;
import java.util.*;

import org.slf4j.*;

import com.broadcom.aiops.field.utils.Utils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

public class TestDSConfig {
	static Logger logger = LoggerFactory.getLogger(TestDSConfig.class);

	public static void main(String[] args) throws Exception {
		ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
		File configFile = new File("connector-config.yml");
		JsonNode configRoot = ConfigUtils.loadAndParseYaml( "config/aveva.yml" );		

		JsonNode node = configRoot.get( "settings" );
		JsonObject settingsObj = new JsonObject( (ObjectNode) node );

		ObjectNode obj = settingsObj.getNode();
		
				Iterator<Map.Entry<String, JsonNode>> fields = obj.fields();
		while (fields.hasNext()) {
		    Map.Entry<String, JsonNode> entry = fields.next();
		    String fieldName = entry.getKey();
		    JsonNode valueNode = entry.getValue();

		    JsonNodeType type = valueNode.getNodeType(); // OBJECT, ARRAY, STRING, NUMBER, BOOLEAN, NULL, etc.
		    System.out.println(fieldName + " : " + type);
		}

		ArrayNode arr = settingsObj.getAsArray( "severityMaps" );
		//ArrayNode arr = ( ArrayNode ) settingsObj.getNode().get( "severityMaps" );
	}
}
 
