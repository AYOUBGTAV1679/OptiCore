package dev.opticore.ctm;

/**
 * A block face with the in-plane axes used to find connected-texture neighbours.
 * Axes are world-space integer vectors. For every face, right x up == outward normal
 * (checked by CtmFaceSelfTest). Whether "up" matches vanilla's UV orientation for the
 * top and bottom faces has NOT been verified in a live client.
 */
public enum CtmFace {
    DOWN (0, -1, 0,   1, 0, 0,   0, 0, 1),
    UP   (0,  1, 0,   1, 0, 0,   0, 0, -1),
    NORTH(0, 0, -1,  -1, 0, 0,   0, 1, 0),
    SOUTH(0, 0,  1,   1, 0, 0,   0, 1, 0),
    WEST (-1, 0, 0,   0, 0, 1,   0, 1, 0),
    EAST ( 1, 0, 0,   0, 0, -1,  0, 1, 0);

    public final int nx, ny, nz;
    public final int rx, ry, rz;
    public final int ux, uy, uz;

    CtmFace(int nx, int ny, int nz, int rx, int ry, int rz, int ux, int uy, int uz) {
        this.nx = nx; this.ny = ny; this.nz = nz;
        this.rx = rx; this.ry = ry; this.rz = rz;
        this.ux = ux; this.uy = uy; this.uz = uz;
    }

    /** Offset of the in-plane neighbour at (right = r, up = u) relative to a block. Returns {dx,dy,dz}. */
    public int[] offset(int r, int u) {
        return new int[] { rx * r + ux * u, ry * r + uy * u, rz * r + uz * u };
    }
}
