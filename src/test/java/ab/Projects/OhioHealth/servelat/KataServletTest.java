package ab.Projects.OhioHealth.servelat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.webresources.DirResourceSet;
import org.apache.catalina.webresources.StandardRoot;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the web app in an embedded Tomcat, so the servlet, web.xml and index.jsp are tested together. */
class KataServletTest {

	private static final HttpClient CLIENT = HttpClient.newHttpClient();

	@TempDir
	static Path tomcatDir;

	private static Tomcat tomcat;
	private static String baseUrl;

	@BeforeAll
	static void startServer() throws Exception {
		tomcat = new Tomcat();
		tomcat.setBaseDir(tomcatDir.toString());
		tomcat.setPort(0);
		tomcat.getConnector();
		tomcat.getHost().setAppBase(tomcatDir.toString());

		Context context = tomcat.addWebapp("/Babysitter", new File("src/main/webapp").getAbsolutePath());
		File classes = new File(KataServlet.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		StandardRoot resources = new StandardRoot(context);
		resources.addPreResources(new DirResourceSet(resources, "/WEB-INF/classes", classes.getAbsolutePath(), "/"));
		context.setResources(resources);

		tomcat.start();
		baseUrl = "http://localhost:" + tomcat.getConnector().getLocalPort() + "/Babysitter/";
	}

	@AfterAll
	static void stopServer() throws Exception {
		tomcat.stop();
		tomcat.destroy();
	}

	private static HttpResponse<String> get(String path) throws Exception {
		return CLIENT.send(HttpRequest.newBuilder(URI.create(baseUrl + path)).build(), HttpResponse.BodyHandlers.ofString());
	}

	private static HttpResponse<String> post(String start, String startAmPm, String bed, String bedAmPm, String end, String endAmPm) throws Exception {
		String form = "inputStartTime=" + encode(start) + "&inputStartAmPm=" + encode(startAmPm)
				+ "&inputBedtime=" + encode(bed) + "&inputBedtimeAmPm=" + encode(bedAmPm)
				+ "&inputEndTime=" + encode(end) + "&inputEndAmPm=" + encode(endAmPm);
		HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "KaraServlet"))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(form))
				.build();
		return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	/** The AM/PM choice that is preselected in the given drop-down. */
	private static String selected(String body, String name) {
		String select = body.substring(body.indexOf("name=\"" + name + "\">"));
		select = select.substring(0, select.indexOf("</select>"));
		boolean am = select.contains("<option selected>AM");
		boolean pm = select.contains("<option selected>PM");
		assertTrue(am ^ pm, "exactly one option should be selected: " + select);
		return am ? "AM" : "PM";
	}

	private static void assertHour(String body, String name, String expected) {
		String input = body.substring(body.indexOf("name=\"" + name + "\""));
		input = input.substring(0, input.indexOf('>'));
		assertTrue(input.contains("value=\"" + expected + "\""), input);
	}

	@Test
	void emptyFormDefaultsToAnEveningShift() throws Exception {
		HttpResponse<String> page = get("");
		assertEquals(200, page.statusCode());
		assertEquals("PM", selected(page.body(), "inputStartAmPm"));
		assertEquals("PM", selected(page.body(), "inputBedtimeAmPm"));
		assertEquals("AM", selected(page.body(), "inputEndAmPm"));
		assertHour(page.body(), "inputStartTime", "");
		assertFalse(page.body().contains("class=\"alert"), page.body());
	}

	@Test
	void showsPaymentAboveTheFormAndKeepsTheTimes() throws Exception {
		HttpResponse<String> page = post("6", "PM", "12", "AM", "2", "AM");
		assertEquals(200, page.statusCode());
		assertTrue(page.body().contains("Payment: $104"), page.body());
		assertHour(page.body(), "inputStartTime", "6");
		assertHour(page.body(), "inputBedtime", "12");
		assertHour(page.body(), "inputEndTime", "2");
		assertEquals("PM", selected(page.body(), "inputStartAmPm"));
		assertEquals("AM", selected(page.body(), "inputBedtimeAmPm"));
		assertEquals("AM", selected(page.body(), "inputEndAmPm"));
	}

	@Test
	void keepsAnEndTimeBeforeMidnight() throws Exception {
		HttpResponse<String> page = post("5", "PM", "8", "PM", "10", "PM");
		assertTrue(page.body().contains("Payment: $52"), page.body());
		assertEquals("PM", selected(page.body(), "inputEndAmPm"));
	}

	@Test
	void reportsInvalidStartTimeAndKeepsTheInput() throws Exception {
		HttpResponse<String> page = post("11", "AM", "11", "PM", "2", "AM");
		assertEquals(400, page.statusCode());
		assertTrue(page.body().contains("Error on start time"), page.body());
		assertFalse(page.body().contains("Payment:"), page.body());
		assertHour(page.body(), "inputStartTime", "11");
		assertEquals("AM", selected(page.body(), "inputStartAmPm"));
	}

	@Test
	void explainsOutOfOrderTimes() throws Exception {
		HttpResponse<String> bed = post("9", "PM", "7", "PM", "2", "AM");
		assertEquals(400, bed.statusCode());
		assertTrue(bed.body().contains("bedtime must be after start time"), bed.body());

		HttpResponse<String> end = post("6", "PM", "11", "PM", "10", "PM");
		assertEquals(400, end.statusCode());
		assertTrue(end.body().contains("end time must be after bedtime"), end.body());
	}

	@Test
	void missingHourIsABadRequestAndKeepsTheOthers() throws Exception {
		HttpResponse<String> page = post("", "PM", "11", "PM", "2", "AM");
		assertEquals(400, page.statusCode());
		assertTrue(page.body().contains("Please enter"), page.body());
		assertHour(page.body(), "inputStartTime", "");
		assertHour(page.body(), "inputBedtime", "11");
	}

	@Test
	void neverEchoesRawInput() throws Exception {
		String attack = "\"><script>alert(1)</script>";
		HttpResponse<String> page = post(attack, attack, attack, attack, attack, attack);
		assertEquals(400, page.statusCode());
		assertFalse(page.body().contains("<script>alert"), page.body());
	}

	@Test
	void openingTheServletUrlDirectlyGoesToTheForm() throws Exception {
		HttpResponse<String> page = get("KaraServlet");
		assertEquals(302, page.statusCode());
		assertTrue(page.headers().firstValue("Location").orElse("").endsWith("/Babysitter/"));
	}
}
