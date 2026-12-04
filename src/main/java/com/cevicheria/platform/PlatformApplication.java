package com.cevicheria.platform;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class PlatformApplication {

	public static void main(String[] args) {
		// Las fechas del negocio (pedidos, comprobantes, turnos, vencimiento de lotes) se registran
		// en hora de Perú aunque el servidor esté en UTC. APP_TIMEZONE permite cambiarla.
		String zone = System.getenv().getOrDefault("APP_TIMEZONE", "America/Lima");
		TimeZone.setDefault(TimeZone.getTimeZone(zone));
		SpringApplication.run(PlatformApplication.class, args);
	}
}
