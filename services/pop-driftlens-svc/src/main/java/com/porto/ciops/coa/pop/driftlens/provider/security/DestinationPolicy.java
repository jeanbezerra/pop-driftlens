package com.porto.ciops.coa.pop.driftlens.provider.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.*;
import java.util.*;

@Component
public class DestinationPolicy {

    private final Set<String> hosts;

    public DestinationPolicy(@Value("${driftlens.allowed-hosts:}") String hosts) {
        this.hosts = new HashSet<>(Arrays.asList(hosts.toLowerCase(Locale.ROOT).split(",")));
    }

    public URI validate(String value) {
        URI uri = URI.create(value);
        if (!"https".equals(uri.getScheme())
                || uri.getHost() == null
                || uri.getUserInfo() != null
                || uri.getQuery() != null
                || uri.getFragment() != null
                || uri.getPort() != -1 && uri.getPort() != 443
                || !hosts.contains(uri.getHost().toLowerCase(Locale.ROOT))
                || !Set.of("", "/").contains(uri.getPath()))
            throw new IllegalArgumentException("Destination must be an allowed HTTPS SaaS origin");
        try {
            for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
                byte[] bytes = address.getAddress();
                boolean privateV6 = bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
                boolean reservedV4 =
                        bytes.length == 4
                                && ((bytes[0] & 255) == 0
                                        || (bytes[0] & 255) == 100
                                                && (bytes[1] & 255) >= 64
                                                && (bytes[1] & 255) <= 127
                                        || (bytes[0] & 255) == 198
                                                && ((bytes[1] & 255) == 18
                                                        || (bytes[1] & 255) == 19));
                if (address.isAnyLocalAddress()
                        || address.isLoopbackAddress()
                        || address.isSiteLocalAddress()
                        || address.isLinkLocalAddress()
                        || address.isMulticastAddress()
                        || privateV6
                        || reservedV4)
                    throw new IllegalArgumentException("Private destination rejected");
            }
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Unresolvable destination");
        }
        return URI.create(uri.getScheme() + "://" + uri.getHost());
    }
}
