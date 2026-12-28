package eu.frigo.dispensa.adapter;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import java.util.ArrayList;
import java.util.List;

import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.ui.ProductListFragment; // Il fragment che mostra i prodotti per una location

public class LocationViewPagerAdapter extends FragmentStateAdapter {

    private final List<StorageLocation> storageLocations = new ArrayList<>();
    private Context context;

    public LocationViewPagerAdapter(@NonNull FragmentActivity fragmentActivity) {
        super(fragmentActivity);
    }

    public void setLocations(List<StorageLocation> newLocations) {
        if (newLocations != null && isSameLocationList(this.storageLocations, newLocations)) {
            return;
        }
        this.storageLocations.clear();
        if (newLocations != null) {
            this.storageLocations.addAll(newLocations);
        }
        notifyDataSetChanged();
    }

    private boolean isSameLocationList(List<StorageLocation> oldList, List<StorageLocation> newList) {
        if (oldList.size() != newList.size()) return false;
        for (int i = 0; i < oldList.size(); i++) {
            StorageLocation a = oldList.get(i);
            StorageLocation b = newList.get(i);
            if (a.dispensaId != b.dispensaId
                    || !java.util.Objects.equals(a.getInternalKey(), b.getInternalKey())
                    || !java.util.Objects.equals(a.getName(), b.getName())
                    || !java.util.Objects.equals(a.getIconKey(), b.getIconKey())
                    || a.isPredefined() != b.isPredefined()
                    || a.isDefault() != b.isDefault()) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        StorageLocation currentLocation = storageLocations.get(position);
        Fragment fragment = ProductListFragment.newInstance(currentLocation.getInternalKey());
        context= fragment.getContext();
        return fragment;
    }

    @Override
    public int getItemCount() {
        return storageLocations.size();
    }

    @Override
    public long getItemId(int position) {
        if (position >= 0 && position < storageLocations.size()) {
            StorageLocation loc = storageLocations.get(position);
            String key = loc.getInternalKey() != null ? loc.getInternalKey() : "";
            return ((long) loc.dispensaId << 32) | (key.hashCode() & 0xFFFFFFFFL);
        }
        return RecyclerView.NO_ID;
    }

    @Override
    public boolean containsItem(long itemId) {
        for (StorageLocation loc : storageLocations) {
            String key = loc.getInternalKey() != null ? loc.getInternalKey() : "";
            long id = ((long) loc.dispensaId << 32) | (key.hashCode() & 0xFFFFFFFFL);
            if (id == itemId) {
                return true;
            }
        }
        return false;
    }

    public String getPageTitle(int position) {
        if (position >= 0 && position < storageLocations.size()) {
            return eu.frigo.dispensa.util.LocationFormatter.getLocalizedName(context, storageLocations.get(position));
        }
        return null;
    }

    @Nullable
    public String getLocationInternalKeyAt(int position) {
        if (position >= 0 && position < storageLocations.size()) {
            return storageLocations.get(position).getInternalKey();
        }
        return null;
    }

    public StorageLocation getLocationAt(int position) {
        if (position >= 0 && position < storageLocations.size()) {
            return storageLocations.get(position);
        }
        return null;
    }
}
