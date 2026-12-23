package com.example.campusdashcommon;

import java.time.Instant;

/**
 * Optional bean for {@link ThrottlingAspect}: counts the accepted orders of a restaurant in the service's database.
 * With it, all instances of the ordering service share one limit and a restart does not reset it (NFR-04). Without
 * it the aspect counts in memory.
 */
public interface RecentOrders {

    long countSince(String restaurantId, Instant since);
}
