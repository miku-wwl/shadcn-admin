package com.shadcn.admin.users;

public enum Role {
    superadmin, admin, manager, cashier;

    public boolean canManage(Role target) {
        return this == superadmin || (this == admin && (target == manager || target == cashier));
    }
}
