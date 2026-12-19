package controller;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import entity.User;
import java.io.IOException;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.hibernate.Criteria;
import org.hibernate.Session;
import org.hibernate.criterion.Restrictions;
import util.HibernateUtil;

@WebServlet(name = "SignInController", urlPatterns = {"/SignInController"})
public class SignInController extends HttpServlet {

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        String countryCode = request.getParameter("countryCode");
        String contactNo = request.getParameter("contactNo");

        Gson gson = new Gson();
        JsonObject responseObject = new JsonObject();
        responseObject.addProperty("status", false);

        if (countryCode == null || countryCode.isEmpty()) {
            responseObject.addProperty("message", "Country code is required");
        } else if (contactNo == null || contactNo.isEmpty()) {
            responseObject.addProperty("message", "Contact number is required");
        } else {
            Session s = null; // --- MODIFICATION: Declare session outside try
            try {
                s = HibernateUtil.getSessionFactory().openSession(); // --- MODIFICATION: Open session in try
                Criteria criteria = s.createCriteria(User.class);
                criteria.add(Restrictions.eq("countryCode", countryCode));
                criteria.add(Restrictions.eq("contactNo", contactNo));
                
                User user = (User) criteria.uniqueResult();

                if (user != null) {
                    responseObject.addProperty("status", true);
                    responseObject.addProperty("userId", user.getId());
                    responseObject.addProperty("message", "Login Successful!");
                } else {
                    responseObject.addProperty("message", "No account found with this phone number. Please sign up.");
                }
            } catch (Exception e) {
                e.printStackTrace();
                responseObject.addProperty("message", "An error occurred on the server.");
            } finally {
                // --- MODIFICATION: Add finally block to close the session ---
                if (s != null && s.isOpen()) {
                    s.close();
                }
            }
        }

        response.setContentType("application/json");
        response.getWriter().write(gson.toJson(responseObject));
    }
}