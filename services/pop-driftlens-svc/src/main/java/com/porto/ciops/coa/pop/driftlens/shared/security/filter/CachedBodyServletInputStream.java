package com.porto.ciops.coa.pop.driftlens.shared.security.filter;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;

import java.io.ByteArrayInputStream;

public class CachedBodyServletInputStream extends ServletInputStream {
    private final ByteArrayInputStream stream;

    public CachedBodyServletInputStream(byte[] body) {
        this.stream = new ByteArrayInputStream(body);
    }

    @Override
    public int read() {
        return stream.read();
    }

    @Override
    public boolean isFinished() {
        return stream.available() == 0;
    }

    @Override
    public boolean isReady() {
        return true;
    }

    @Override
    public void setReadListener(ReadListener listener) {
        throw new UnsupportedOperationException();
    }
}
