package org.tauasa.faux.web;

import java.util.List;

import org.tauasa.faux.CompanyGenerator;
import org.tauasa.faux.model.Company;
import org.tauasa.faux.model.Person;

/**
 * One company on the Companies page, named by where it came from rather than
 * by its text: the seed of the companies it was generated with, and its
 * position among them, in the order generated. With the people page's real
 * companies setting, that always gives the same company, so a request never
 * carries a company's name or domain, only numbers.
 *
 * <p>faux-person can't set a person's employer, so the people are generated as
 * usual and then given this one: each keeps everything else, and their email
 * moves to the company's domain, as faux-person makes it from the employer's.
 *
 * @param seed     the seed of the companies it's one of
 * @param position its place among them, from 1, in the order generated
 */
public record Employer(long seed, int position) {

    public Employer {
        if (position < 1) {
            throw new IllegalArgumentException("position must be 1 or more: " + position);
        }
    }

    /** The company itself: the same one the Companies page shows for this seed. */
    public Company company(boolean real) {
        // A seed's companies come out in the same order however many are asked for.
        List<Company> companies = CompanyGenerator.builder().realCompanies(real).seed(seed).build().next(position);
        return companies.get(position - 1);
    }

    /** The same people, each working for this company. */
    public List<Person> hire(List<Person> people, boolean real) {
        Company company = company(real);
        return people.stream().map(p -> new Person(p.name(), p.gender(), p.region(), p.dateOfBirth(),
                emailAt(p.email(), company.domain()), p.phone(), p.address(), company)).toList();
    }

    /** {@code jo.lee12@acme.example} at {@code hartwall.example}: {@code jo.lee12@hartwall.example}. */
    static String emailAt(String email, String domain) {
        return email.substring(0, email.lastIndexOf('@') + 1) + domain;
    }
}
