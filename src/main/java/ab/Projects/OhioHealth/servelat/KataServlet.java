package ab.Projects.OhioHealth.servelat;

import java.io.IOException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import ab.Projects.OhioHealth.kara.KataMain;

/**
 * Handles the payment form. The result (request attribute "payment") or the problem
 * ("error") is shown by index.jsp above the form, which keeps the submitted times.
 */
@WebServlet("/KaraServlet")
public class KataServlet extends HttpServlet {
	private static final long serialVersionUID = 1L;

	private static final String FORM_PAGE = "/index.jsp";

	/** There is nothing to show without a submitted form, so go to the form. */
	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		response.sendRedirect(request.getContextPath() + "/");
	}

	@Override
	protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		String startAmPm = request.getParameter("inputStartAmPm");
		String bedAmPm = request.getParameter("inputBedtimeAmPm");
		String endAmPm = request.getParameter("inputEndAmPm");

		Integer start = parseHour(request.getParameter("inputStartTime"));
		Integer bed = parseHour(request.getParameter("inputBedtime"));
		Integer end = parseHour(request.getParameter("inputEndTime"));

		// Only parsed numbers are echoed into the page, never the raw parameters.
		request.setAttribute("startHour", start);
		request.setAttribute("bedHour", bed);
		request.setAttribute("endHour", end);

		String error;
		if (start == null || bed == null || end == null) {
			error = "Please enter start, bed and end hours (1-12).";
		} else {
			error = findError(start, startAmPm, bed, bedAmPm, end, endAmPm);
		}

		if (error == null) {
			request.setAttribute("payment", KataMain.calculatePayment(
					KataMain.toNightHour(start, startAmPm),
					KataMain.toNightHour(bed, bedAmPm),
					KataMain.toNightHour(end, endAmPm)));
		} else {
			response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
			request.setAttribute("error", error);
		}
		request.getRequestDispatcher(FORM_PAGE).forward(request, response);
	}

	/** Returns the first problem with the shift, or null when it is valid. */
	private static String findError(int start, String startAmPm, int bed, String bedAmPm, int end, String endAmPm) {
		String problem = KataMain.isStartTime(start, startAmPm);
		if (!problem.isEmpty()) {
			return "Error on start time: " + problem;
		}
		problem = KataMain.isBedTime(bed, bedAmPm);
		if (problem.isEmpty() && !KataMain.isTheEventSequencingCorrect(start, startAmPm, bed, bedAmPm)) {
			problem = "bedtime must be after start time";
		}
		if (!problem.isEmpty()) {
			return "Error on bed time: " + problem;
		}
		problem = KataMain.isEndTime(end, endAmPm);
		if (problem.isEmpty() && !KataMain.isTheEventSequencingCorrect(bed, bedAmPm, end, endAmPm)) {
			problem = "end time must be after bedtime";
		}
		return problem.isEmpty() ? null : "Error on end time: " + problem;
	}

	private static Integer parseHour(String value) {
		try {
			return Integer.valueOf(value);
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
