package bg.tues.offload.execution.web;

import bg.tues.offload.machine.MachineProperties;
import java.net.InetAddress;
import org.apache.catalina.connector.Connector;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Opens the second port. What may pass through it is decided by {@link MachineDoor}. */
@Component
@Order(Ordered.LOWEST_PRECEDENCE) // after Spring has set the address of the main port
class MachinePort implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {

	private final Connector connector = new Connector();

	MachinePort(MachineProperties properties) {
		connector.setPort(properties.doorPort());
	}

	/** Same address as the main port, and only this computer if none was set. */
	@Override
	public void customize(TomcatServletWebServerFactory factory) {
		InetAddress address = factory.getAddress() != null ? factory.getAddress() : InetAddress.getLoopbackAddress();
		connector.setProperty("address", address.getHostAddress());
		factory.addAdditionalConnectors(connector);
	}

	/** The real port, because the setting may be 0. Negative while the port is not open. */
	int number() {
		return connector.getLocalPort();
	}

}
