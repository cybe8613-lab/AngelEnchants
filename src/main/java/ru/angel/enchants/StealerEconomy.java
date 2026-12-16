package ru.angel.enchants;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

/** Вся работа с Vault тут, чтобы плагин запускался и без Vault (тогда не работает только «Грабитель»). */
final class StealerEconomy {
    private static Economy econ;

    private StealerEconomy() {
    }

    static boolean available() {
        if (econ == null) {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp != null) econ = rsp.getProvider();
        }
        return econ != null;
    }

    static double balance(OfflinePlayer p) {
        return econ.getBalance(p);
    }

    static void take(OfflinePlayer p, double amount) {
        econ.withdrawPlayer(p, amount);
    }

    static void give(OfflinePlayer p, double amount) {
        econ.depositPlayer(p, amount);
    }
}
