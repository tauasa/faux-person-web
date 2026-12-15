package org.tauasa.faux.web;

import java.util.List;

import org.tauasa.faux.PersonGenerator;
import org.tauasa.faux.model.Company;
import org.tauasa.faux.model.Person;
import org.tauasa.faux.model.Region;

/**
 * One company, named by where it came from rather than by its text, so a
 * request never carries a company's name or domain, only numbers. It comes
 * from one of two places:
 *
 * <ul>
 * <li>The Companies page: its position among every company faux-person has,
 * in the data's order ({@link Kind#allCompanies}), whatever order the page
 * shows them in.</li>
 * <li>The People page ({@code fromPeople}): the employer of one person, by
 * the seed and region of the people it was generated with, and that person's
 * position among them, in the order generated. faux-person draws a person's
 * employer from companies the app can't name another way, so the person is
 * how it's found.</li>
 * </ul>
 *
 * <p>With the page's real companies setting, either always gives the same
 * company. faux-person can't set a person's employer, so the people are
 * generated as usual and then given this one: each keeps everything else, and
 * their email moves to the company's domain, as faux-person makes it from the
 * employer's.
 *
 * @param seed       the seed of the people it's the employer of one of; always 0 for a company
 * @param position   its place, from 1: among every company, or among the people, in the order generated
 * @param fromPeople whether it's a person's employer rather than one of the companies
 * @param region     the people's region, or {@code null} for mixed; always {@code null} for a company
 */
public record Employer(long seed, int position, boolean fromPeople, Region region) {

    /** The {@code employerFrom} value for a company from the Companies page. */
    public static final String FROM_COMPANIES = "companies";
    /** The {@code employerFrom} value for a person's employer. */
    public static final String FROM_PEOPLE = "people";

    public Employer {
        if (position < 1) {
            throw new IllegalArgumentException("position must be 1 or more: " + position);
        }
        if (!fromPeople) {
            region = null;
            seed = 0;
        }
    }

    /** A company from the Companies page: its position among every company, from 1. */
    public Employer(int position) {
        this(0, position, false, null);
    }

    /** The {@code employerFrom} parameter's value: {@code companies} or {@code people}. */
    public String from() {
        return fromPeople ? FROM_PEOPLE : FROM_COMPANIES;
    }

    /** The company itself: the same one the Companies page, or that person, shows for these numbers. */
    public Company company(boolean real) {
        if (fromPeople) {
            // The same people the People page generates for this seed and region, in the same order.
            List<Person> people = PersonGenerator.builder().region(region).realCompanies(real).seed(seed)
                    .clock(Kind.REFERENCE_CLOCK).build().next(position);
            return people.get(position - 1).employer();
        }
        return Kind.allCompanies(real).get(position - 1);
    }

    /** The same people, each working for this company. */
    public List<Person> hire(List<Person> people, boolean real) {
        Company company = company(real);
        return people.stream().map(p -> new Person(p.name(), p.gender(), p.region(), p.dateOfBirth(),
                emailAt(p.email(), company.domain()), p.phone(), p.address(), company, p.jobTitle())).toList();
    }

    /** {@code jo.lee12@acme.example} at {@code hartwall.example}: {@code jo.lee12@hartwall.example}. */
    static String emailAt(String email, String domain) {
        return email.substring(0, email.lastIndexOf('@') + 1) + domain;
    }
}
