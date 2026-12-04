package lucee.runtime.type.scope;

import lucee.runtime.PageContext;
import lucee.runtime.dump.DumpData;
import lucee.runtime.dump.DumpProperties;
import lucee.runtime.dump.DumpTable;
import lucee.runtime.dump.DumpUtil;
import lucee.runtime.dump.SimpleDumpData;
import lucee.runtime.op.Duplicator;
import lucee.runtime.type.CastableStruct;
import lucee.runtime.type.Collection;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.util.StructUtil;

/**
 * Struct created by the URL or Form scope from a field name that contains dots (e.g.
 * "user.name=x" creates url.user.name), tracks where the data comes from.
 */
public abstract class RequestStruct extends CastableStruct {

	private static final long serialVersionUID = 4920442914370158745L;

	public RequestStruct() {
		super(Struct.TYPE_LINKED);
	}

	/**
	 * @return label used by dump, e.g. "URL Struct"
	 */
	public abstract String getLabel();

	protected abstract RequestStruct newInstance();

	@Override
	public Collection duplicate(boolean deepCopy) {
		RequestStruct sct = newInstance();
		Object value = getValue();
		if (value != null) sct.setValue(deepCopy ? Duplicator.duplicate(value, deepCopy) : value);
		StructImpl.copy(this, sct, deepCopy);
		return sct;
	}

	@Override
	public DumpData toDumpData(PageContext pageContext, int maxlevel, DumpProperties dp) {
		Object value = getValue();
		if (value == null) return StructUtil.toDumpTable(this, getLabel(), pageContext, maxlevel, dp);

		DumpTable table = new DumpTable("struct", "#468faf", "#89c2d9", "#000000");
		table.setTitle(getLabel());
		maxlevel--;
		table.appendRow(1, new SimpleDumpData("value"), DumpUtil.toDumpData(value, pageContext, maxlevel, dp));
		table.appendRow(1, new SimpleDumpData("struct"), StructUtil.toDumpTable(this, "Struct", pageContext, maxlevel, dp));
		return table;
	}
}
